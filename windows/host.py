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
import queue
import secrets
import shutil
import socket
import ssl
import struct
import subprocess
import sys
import tempfile
import threading
import time
import wave

ROOT = Path(__file__).resolve().parent
PORT = 47832
HEADER = struct.Struct("!IqH")
DSP_MODES = ("Cinema", "Anime", "Music", "Gaming", "Mirror")


def now():
    return time.monotonic_ns() // 1000


def rear(stereo, intensity, gain):
    samples = array.array("h", stereo)
    return array.array(
        "h",
        (
            int(max(-32768, min(32767, (left - right) * 0.5 * intensity * gain)))
            for left, right in zip(samples[::2], samples[1::2])
        ),
    ).tobytes()


class DspState:
    """Per-session DSP filter, gain ramping, mute, mode, and test chime state."""

    def __init__(self, mode="Cinema", muted=False):
        self.lock = threading.Lock()
        self.mode = mode if mode in DSP_MODES else "Cinema"
        self.muted = bool(muted)
        self.prev_gain = 1.0
        self.hp_x = 0.0
        self.hp_y = 0.0
        self.lp_y = 0.0
        self.chime_pos = 0
        self.chime_total = 0

    def reset_filters(self):
        with self.lock:
            self.hp_x = 0.0
            self.hp_y = 0.0
            self.lp_y = 0.0
            self.prev_gain = 0.0 if self.muted else 1.0

    def set_mode(self, mode):
        if mode not in DSP_MODES:
            raise ValueError(f"Unsupported mode: {mode}")
        with self.lock:
            self.mode = mode

    def set_muted(self, muted):
        with self.lock:
            self.muted = bool(muted)

    def trigger_chime(self, rate=48000, duration_s=0.6):
        with self.lock:
            self.chime_pos = 0
            self.chime_total = max(1, int(rate * duration_s))

    def has_chime(self):
        with self.lock:
            return self.chime_pos < self.chime_total


def process_rear(stereo, mode, intensity, gain, state, rate=48000):
    """Apply selected DSP mode, linear gain ramping, mute, and optional test chime."""
    if mode not in DSP_MODES:
        raise ValueError(f"Unsupported mode: {mode}")
    samples = array.array("h", stereo)
    count = len(samples) // 2
    if count == 0:
        return b""

    with state.lock:
        target_gain = 0.0 if state.muted else float(gain)
        start_gain = state.prev_gain
        hp_x = state.hp_x
        hp_y = state.hp_y
        lp_y = state.lp_y
        chime_pos = state.chime_pos
        chime_total = state.chime_total

    hp_alpha = math.exp(-2.0 * math.pi * (90.0 if mode == "Anime" else 120.0) / max(8000, rate))
    lp_cutoff = 7000.0 if mode == "Cinema" else (10000.0 if mode == "Anime" else 5000.0)
    lp_alpha = 1.0 - math.exp(-2.0 * math.pi * lp_cutoff / max(8000, rate))
    side_scale = 1.1 if mode == "Anime" else 1.0

    out = array.array("h", [0] * count)
    gain_step = (target_gain - start_gain) / count
    fade_samples = max(1, int(rate * 0.02))

    for i in range(count):
        left = samples[2 * i]
        right = samples[2 * i + 1]
        g = start_gain + gain_step * (i + 1)

        if mode == "Mirror":
            sig = (left + right) * 0.5
        else:
            sig = (left - right) * 0.5 * intensity * side_scale
            if mode in ("Cinema", "Anime"):
                hp_y = hp_alpha * (hp_y + sig - hp_x)
                hp_x = sig
                lp_y = lp_y + lp_alpha * (hp_y - lp_y)
                sig = lp_y
            elif mode == "Music":
                lp_y = lp_y + lp_alpha * (sig - lp_y)
                sig = lp_y

        if chime_pos < chime_total:
            freq = 440.0 if chime_pos < chime_total // 2 else 660.0
            env = 1.0
            if chime_pos < fade_samples:
                env = chime_pos / fade_samples
            elif chime_total - chime_pos < fade_samples:
                env = (chime_total - chime_pos) / fade_samples
            tone = 5500.0 * env * math.sin(2.0 * math.pi * freq * chime_pos / rate)
            sig += tone
            chime_pos += 1

        val = int(round(sig * g))
        if val > 32767:
            val = 32767
        elif val < -32768:
            val = -32768
        out[i] = val

    with state.lock:
        state.prev_gain = target_gain
        state.hp_x = hp_x
        state.hp_y = hp_y
        state.lp_y = lp_y
        state.chime_pos = chime_pos
        if state.chime_pos >= state.chime_total:
            state.chime_pos = 0
            state.chime_total = 0

    return out.tobytes()


def pcm_rms(pcm_bytes):
    """Return normalized RMS (0.0..1.0) for signed 16-bit PCM bytes."""
    samples = array.array("h", pcm_bytes)
    if not samples:
        return 0.0
    total = sum(s * s for s in samples)
    return min(1.0, math.sqrt(total / len(samples)) / 32768.0)


def read_exact(stream, count):
    data = bytearray()
    while len(data) < count:
        part = stream.read(count - len(data))
        if not part:
            raise EOFError("Stream closed")
        data.extend(part)
    return bytes(data)


def identity(folder):
    bundled = ROOT / "tls/openssl.exe"
    openssl = (
        str(bundled)
        if bundled.exists()
        else shutil.which("openssl")
        or str(Path(os.environ.get("ProgramFiles", "")) / "Git/mingw64/bin/openssl.exe")
    )
    cert, key = Path(folder) / "cert.pem", Path(folder) / "key.pem"
    subprocess.run(
        [
            openssl,
            "req",
            "-new",
            "-newkey",
            "rsa:2048",
            "-x509",
            "-nodes",
            *(["-config", str(ROOT / "tls/openssl.cnf")] if bundled.exists() else []),
            "-days",
            "1",
            "-subj",
            "/CN=SurroundLink",
            "-keyout",
            str(key),
            "-out",
            str(cert),
        ],
        check=True,
        stderr=subprocess.PIPE,
    )
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(cert, key)
    pin = hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).digest()
    return ctx, pin


@contextlib.contextmanager
def source(args, stop_event=None):
    if args.wav:
        with wave.open(args.wav, "rb") as wav:
            if wav.getnchannels() != 2 or wav.getsampwidth() != 2:
                raise ValueError("Select stereo 16-bit PCM WAV")
            yield wav.getframerate(), wav.readframes
    else:
        proc = subprocess.Popen([ROOT / "build/Capture.exe"], stdout=subprocess.PIPE)
        try:
            rate, = struct.unpack("<I", read_exact(proc.stdout, 4))
            chunks = queue.Queue(maxsize=12)
            closed = threading.Event()

            def pump():
                try:
                    while not closed.is_set() and not (stop_event and stop_event.is_set()):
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

            def read(frames, timeout=0.25):
                try:
                    return chunks.get(timeout=timeout)
                except queue.Empty:
                    if closed.is_set() or (stop_event and stop_event.is_set()):
                        raise EOFError("Capture ended")
                    return None

            try:
                yield rate, read
            finally:
                closed.set()
        finally:
            proc.terminate()
            try:
                proc.wait(timeout=2)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
            if proc.stdout:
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


def session(conn, token, args, dsp=None, stop_event=None):
    # SocketIO.write can return a short count. TLS sendall writes complete records.
    if dsp is None:
        dsp = DspState(mode=getattr(args, "mode", "Gaming"))
    dsp.reset_filters()
    with conn.makefile("rb") as reader:
        class Wire:
            read = reader.read
            write = conn.sendall

        stream = Wire()
        handshake(stream, token)
        src_ctx = source(args) if stop_event is None else source(args, stop_event=stop_event)
        with src_ctx as (rate, read), contextlib.ExitStack() as stack:
            if not 8000 <= rate <= 192000:
                raise ValueError("Unsupported sample rate")
            frames = rate // 100
            stream.write(struct.pack("!I", rate))
            front = None
            if args.wav:
                from front import Front
                front = stack.enter_context(Front(rate))
            desktop = getattr(args, "desktop", False)
            if desktop:
                print(f"STREAM {rate} Hz · authenticated · {dsp.mode}", flush=True)
            seq = 0
            origin = now()
            loopback_origin = None
            loopback_seq = 0
            last_wall = 0
            while not (stop_event and stop_event.is_set()):
                if dsp.has_chime() and not args.wav:
                    stereo = read(frames, timeout=0.01) if "timeout" in read.__code__.co_varnames else read(frames)
                    if stereo is None:
                        stereo = b"\x00" * (frames * 4)
                else:
                    stereo = read(frames)
                if stereo is None:
                    loopback_origin = None
                    if desktop and seq % 10 == 0:
                        print("LEVEL 0.000 0.000", flush=True)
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
                frame_us = frames * 1000000 // rate
                wall = now()
                if front:
                    timestamp = origin + seq * frame_us
                    time.sleep(max(0, (timestamp - wall) / 1e6))
                    base_us = 100000
                    front_target = timestamp + base_us + (max(0, -args.delay) * 1000)
                    rear_target = timestamp + base_us + (max(0, args.delay) * 1000)
                else:
                    if loopback_origin is None or (wall - last_wall) > 150000:
                        loopback_origin = wall - frame_us
                        loopback_seq = 0
                    else:
                        loopback_seq += 1
                    last_wall = wall
                    timestamp = loopback_origin + loopback_seq * frame_us
                    rear_target = timestamp + max(0, args.delay) * 1000
                with dsp.lock:
                    mode = dsp.mode
                pcm = process_rear(stereo, mode, args.intensity, args.rear, dsp, rate=rate)
                stream.write(HEADER.pack(seq & 0xffffffff, rear_target, len(pcm)) + pcm)
                if front:
                    front.enqueue(stereo, args.front, front_target)
                seq += 1
                if desktop and seq % 10 == 0:
                    f_rms = pcm_rms(stereo)
                    r_rms = pcm_rms(pcm)
                    print(f"LEVEL {f_rms:.3f} {r_rms:.3f}", flush=True)
                if desktop and seq % 100 == 0:
                    print(f"STREAM {rate} Hz · {seq} frames transmitted · {mode}", flush=True)


def gain(value):
    v = float(value)
    if not math.isfinite(v) or not 0 <= v <= 1:
        raise argparse.ArgumentTypeError("Use 0 through 1")
    return v


def apply_desktop_command(line, args, dsp, stop_event, server_ref=None, active_conn_ref=None):
    """Process one control line from the desktop host supervisor."""
    text = line.lstrip("\ufeff").strip()
    if not text:
        return True
    if text == "STOP":
        stop_event.set()
        for ref in (active_conn_ref, server_ref):
            sock = ref[0] if ref else None
            if sock is not None:
                try:
                    sock.close()
                except OSError:
                    pass
        return False
    parts = text.split()
    cmd = parts[0].upper()
    if cmd == "MODE" and len(parts) == 2:
        try:
            dsp.set_mode(parts[1])
        except ValueError:
            pass
    elif cmd == "MUTE" and len(parts) == 2:
        dsp.set_muted(parts[1] == "1")
    elif cmd == "DELAY" and len(parts) == 2:
        try:
            d = int(parts[1])
            if -500 <= d <= 500:
                args.delay = d
        except ValueError:
            pass
    elif cmd == "TEST":
        dsp.trigger_chime(rate=48000)
    elif len(parts) == 2:
        try:
            args.rear, args.intensity = gain(parts[0]), gain(parts[1])
        except (ValueError, argparse.ArgumentTypeError):
            pass
    return True


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--bind", required=True, type=ipaddress.IPv4Address, help="IPv4 address on the phone-facing adapter")
    p.add_argument("--wav", help="Controlled playback of stereo PCM16 WAV. Default: live system loopback")
    for channel in ("front", "rear", "intensity"):
        p.add_argument("--" + channel, type=gain, default=1)
    p.add_argument("--delay", type=int, choices=range(-500, 501), metavar="-500..500", default=100)
    p.add_argument("--mode", choices=DSP_MODES, default="Cinema")
    p.add_argument("--desktop", action="store_true")
    args = p.parse_args()
    if args.bind.is_unspecified or args.bind.is_multicast:
        p.error("Choose one local interface address")

    dsp = DspState(mode=args.mode)
    stop_event = threading.Event()
    server_ref = [None]
    active_conn_ref = [None]

    if args.desktop:
        def control():
            while True:
                line = sys.stdin.readline()
                if not line:
                    break
                if not apply_desktop_command(line, args, dsp, stop_event, server_ref, active_conn_ref):
                    return
            stop_event.set()
            if server_ref[0] is not None:
                try:
                    server_ref[0].close()
                except OSError:
                    pass

        threading.Thread(target=control, daemon=True).start()

    token = secrets.token_bytes(16)
    with tempfile.TemporaryDirectory() as folder:
        tls, pin = identity(folder)
    with socket.socket() as server:
        server_ref[0] = server
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind((str(args.bind), PORT))
        server.listen(2)
        server.settimeout(1.0)
        ticket = base64.urlsafe_b64encode(pin + token).decode()
        print(f"Host {args.bind}:{PORT}\nPairing ticket: {ticket}\nCtrl+C to stop.", flush=True)
        while not stop_event.is_set():
            try:
                raw, _ = server.accept()
            except socket.timeout:
                continue
            except OSError:
                break
            with raw:
                active_conn_ref[0] = raw
                raw.settimeout(4)
                raw.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                try:
                    with tls.wrap_socket(raw, server_side=True) as conn:
                        session(conn, token, args, dsp=dsp, stop_event=stop_event)
                except (EOFError, OSError, ValueError, wave.Error) as error:
                    if not stop_event.is_set():
                        print("Session ended:", error, flush=True)
                finally:
                    active_conn_ref[0] = None


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
