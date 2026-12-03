"""SurroundLink foreground host. Python 3.11, Windows, no pip dependencies."""
import argparse
import array
import base64
import contextlib
import hashlib
import hmac
import ipaddress
import math
import os
from pathlib import Path
import secrets
import queue
import threading
import shutil
import socket
import ssl
import struct
import subprocess
import tempfile
import time
import wave

ROOT = Path(__file__).resolve().parent
PORT = 47832
HEADER = struct.Struct("!IqH")


def now():
    return time.monotonic_ns() // 1000


def rear(stereo, intensity, gain):
    samples = array.array("h", stereo)
    return array.array("h", (int(max(-32768, min(32767, (left - right) * .5 * intensity * gain)))
                             for left, right in zip(samples[::2], samples[1::2]))).tobytes()


def read_exact(stream, count):
    data = bytearray()
    while len(data) < count:
        part = stream.read(count - len(data))
        if not part:
            raise EOFError("Stream closed")
        data.extend(part)
    return bytes(data)


def identity(folder):
    openssl = shutil.which("openssl") or str(Path(os.environ.get("ProgramFiles", "")) / "Git/mingw64/bin/openssl.exe")
    cert, key = Path(folder) / "cert.pem", Path(folder) / "key.pem"
    subprocess.run([openssl, "req", "-new", "-newkey", "rsa:2048", "-x509", "-nodes",
                    "-days", "1", "-subj", "/CN=SurroundLink", "-keyout", str(key),
                    "-out", str(cert)], check=True, stderr=subprocess.PIPE)
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(cert, key)
    pin = hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).digest()
    return ctx, pin


@contextlib.contextmanager
def source(args):
    if args.wav:
        with wave.open(args.wav, "rb") as wav:
            if wav.getnchannels() != 2 or wav.getsampwidth() != 2:
                raise ValueError("Select stereo 16-bit PCM WAV")
            yield wav.getframerate(), wav.readframes
    else:
        proc = subprocess.Popen([ROOT / "build/Capture.exe"], stdout=subprocess.PIPE)
        try:
            rate, = struct.unpack("<I", read_exact(proc.stdout, 4))
            chunks = queue.Queue(maxsize=6)
            closed = threading.Event()
            def pump():
                try:
                    while not closed.is_set():
                        block = read_exact(proc.stdout, rate // 100 * 4)
                        try:
                            chunks.put_nowait(block)
                        except queue.Full:
                            try:
                                chunks.get_nowait()
                            except queue.Empty:
                                pass
                            chunks.put_nowait(block)
                except (EOFError, OSError):
                    pass
                finally:
                    closed.set()
            worker = threading.Thread(target=pump, daemon=True)
            worker.start()
            def read(frames):
                try:
                    return chunks.get(timeout=.25)
                except queue.Empty:
                    if closed.is_set():
                        raise EOFError("Capture ended")
                    return None
            try:
                yield rate, read
            finally:
                closed.set()
        finally:
            proc.terminate()
            proc.wait()
            proc.stdout.close()


def handshake(stream, token):
    if not hmac.compare_digest(read_exact(stream, 20), b"SL01" + token):
        raise ValueError("Pairing failed")
    stream.write(b"OK")
    clock_probes(stream)


def clock_probes(stream):
    for _ in range(5):
        if read_exact(stream, 1) != b"\x01":
            raise ValueError("Invalid clock probe")
        received = now()
        stream.write(struct.pack("!qq", received, now()))


def session(conn, token, args):
    # SocketIO.write can return a short count. TLS sendall writes complete records.
    with conn.makefile("rb") as reader:
        class Wire:
            read = reader.read
            write = conn.sendall
        stream = Wire()
        handshake(stream, token)
        with source(args) as (rate, read), contextlib.ExitStack() as stack:
            if not 8000 <= rate <= 192000:
                raise ValueError("Unsupported sample rate")
            frames = rate // 100
            stream.write(struct.pack("!I", rate))
            front = None
            if args.wav:
                from front import Front
                front = stack.enter_context(Front(rate))
            seq = 0
            origin = now()
            while True:
                stereo = read(frames)
                if stereo is None:
                    # Authenticate liveness during WASAPI silence, including phone Stop.
                    stream.write(HEADER.pack(seq & 0xffffffff, 0, 0))
                    clock_probes(stream)
                    continue
                if seq and seq % 1000 == 0:
                    stream.write(HEADER.pack(seq & 0xffffffff, 0, 0))
                    clock_probes(stream)
                if not stereo:
                    if front:
                        front.drain()
                    return
                timestamp = origin + seq * frames * 1000000 // rate if front else now()
                if front:
                    time.sleep(max(0, (timestamp - now()) / 1e6))
                pcm = rear(stereo, args.intensity, args.rear)
                stream.write(HEADER.pack(seq & 0xffffffff, timestamp + args.delay * 1000, len(pcm)) + pcm)
                if front:
                    front.enqueue(stereo, args.front, timestamp + args.delay * 1000)
                seq += 1


def gain(value):
    v = float(value)
    if not math.isfinite(v) or not 0 <= v <= 1:
        raise argparse.ArgumentTypeError("Use 0 through 1")
    return v


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--bind", required=True, type=ipaddress.IPv4Address, help="IPv4 address on the phone-facing adapter")
    p.add_argument("--wav", help="Controlled playback of stereo PCM16 WAV. Default: live system loopback")
    for channel in ("front", "rear", "intensity"):
        p.add_argument("--" + channel, type=gain, default=1)
    p.add_argument("--delay", type=int, choices=range(0, 501), metavar="0..500", default=100)
    args = p.parse_args()
    if args.bind.is_unspecified or args.bind.is_multicast:
        p.error("Choose one local interface address")
    token = secrets.token_bytes(16)
    with tempfile.TemporaryDirectory() as folder:
        tls, pin = identity(folder)
    with socket.socket() as server:
        server.bind((str(args.bind), PORT))
        server.listen(2)
        ticket = base64.urlsafe_b64encode(pin + token).decode()
        print(f"Host {args.bind}:{PORT}\nPairing ticket: {ticket}\nCtrl+C to stop.", flush=True)
        while True:
            raw, _ = server.accept()
            with raw:
                raw.settimeout(4)
                raw.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                try:
                    with tls.wrap_socket(raw, server_side=True) as conn:
                        session(conn, token, args)
                except (EOFError, OSError, ValueError, wave.Error) as error:
                    print("Session ended:", error, flush=True)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
