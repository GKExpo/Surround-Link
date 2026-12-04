"""Encrypted Bluetooth Classic RFCOMM audio transport (SLB1 with AES-256-GCM)."""
import base64
import json
import queue
import secrets
import socket
import struct
import subprocess
import threading
import time
from pathlib import Path
from crypto_gcm import Aes256Gcm
from .base import AudioTransport, CODEC_OPUS

ROOT = Path(__file__).resolve().parent.parent
SERVICE_UUID = "7f2d6e40-8a1c-4b9e-9c3d-5f1a2b3c4d5e"
SLB1_HEADER = struct.Struct("!BB8sIQB")  # type(1) + codec(1) + sid(8) + seq(4) + target(8) + flags(1) = 23 bytes
TYPE_AUDIO = 0
TYPE_CONTROL = 1
TYPE_PROBE = 2
TYPE_PONG = 3


def find_bt_helper():
    for cand in (ROOT / "build" / "BluetoothHelper.exe", ROOT / "engine" / "build" / "BluetoothHelper.exe"):
        if cand.exists():
            return cand
    raise FileNotFoundError("BluetoothHelper.exe not found")


def _helper_json(args):
    exe = find_bt_helper()
    proc = subprocess.run([str(exe)] + args, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=15)
    if proc.returncode != 0:
        err = proc.stderr.decode("utf-8", errors="replace").strip()
        raise RuntimeError(err or f"BluetoothHelper exited with {proc.returncode}")
    lines = [l.strip() for l in proc.stdout.decode("utf-8", errors="replace").splitlines() if l.strip()]
    return [json.loads(l) for l in lines]


def list_bt_devices(inquire=False):
    args = ["--inquire"] if inquire else ["--list"]
    return _helper_json(args)


def probe_rfcomm_channel(bt_address):
    res = _helper_json(["--probe-rfcomm", bt_address])
    if not res:
        raise RuntimeError(f"No SurroundLink RFCOMM service found on {bt_address}")
    return res[0]


def _read_line(sock, timeout_s=45.0):
    sock.settimeout(timeout_s)
    buf = bytearray()
    while len(buf) < 8192:
        b = sock.recv(1)
        if not b:
            raise EOFError("Bluetooth socket closed during handshake")
        if b == b"\n":
            return buf.decode("utf-8", errors="replace").rstrip("\r")
        buf.extend(b)
    raise ValueError("Handshake line too long")


class BluetoothAudioTransport(AudioTransport):
    """Connects over AF_BLUETOOTH RFCOMM, runs mutual RSA auth, and streams AES-256-GCM frames."""

    def __init__(self, bt_address, channel=None, approval_callback=None,
                 op_mode="cinema", codec_id=CODEC_OPUS, frame_ms=10, bitrate=96000, rate=48000):
        self.name = "bluetooth-rfcomm"
        self.bt_address = bt_address
        self.rate = rate
        self.frame_ms = frame_ms
        self.codec_id = codec_id

        if not hasattr(socket, "AF_BLUETOOTH") or not hasattr(socket, "BTPROTO_RFCOMM"):
            raise RuntimeError("This Python runtime does not support Windows Bluetooth RFCOMM sockets")

        if channel is None or channel <= 0:
            info = probe_rfcomm_channel(bt_address)
            channel = int(info.get("channel", -1))
            if channel <= 0:
                raise RuntimeError("Could not resolve Bluetooth RFCOMM channel from SDP; ensure SurroundLink Bluetooth mode is active on the phone")

        self.sock = socket.socket(socket.AF_BLUETOOTH, socket.SOCK_STREAM, socket.BTPROTO_RFCOMM)
        self.sock.settimeout(12.0)
        self.sock.connect((bt_address, channel))

        # 1. Mutual SurroundLink RSA-2048 handshake over RFCOMM (never trust OS pairing alone)
        nonce = secrets.token_hex(16)
        hello = _helper_json(["--host-hello", nonce])[0]
        self.sock.sendall((hello["line"] + "\n").encode("utf-8"))

        phone_line = _read_line(self.sock, timeout_s=15.0)
        parts = phone_line.split("|")
        if len(parts) != 5 or parts[0] != "SLB_PHONE" or parts[3] != nonce:
            raise ValueError("Invalid SLB_PHONE greeting")
        phone_name = base64.b64decode(parts[1]).decode("utf-8", errors="replace")
        phone_mod = parts[2]
        signed_body = "|".join(parts[:4])
        sig = parts[4]

        # Derive 32-byte AES-256-GCM key + 8-byte session ID + 8-byte padding (48 bytes total, RSA-OAEP wrapped)
        aes_key = secrets.token_bytes(32)
        session_id = secrets.token_bytes(8)
        secret_blob = aes_key + session_id + secrets.token_bytes(8)

        wrapped = _helper_json([
            "--verify-and-wrap",
            phone_mod,
            base64.b64encode(signed_body.encode("utf-8")).decode("ascii"),
            sig,
            base64.b64encode(secret_blob).decode("ascii"),
        ])[0]

        if approval_callback is not None:
            approval_callback(phone_name, wrapped["phoneFp"], wrapped["code"])

        # Wait for explicit user approval or trusted auto-approve on Android
        acc_line = _read_line(self.sock, timeout_s=50.0)
        acc_parts = acc_line.split("|")
        if acc_parts[0] == "SLB_DECLINE":
            raise PermissionError(f"{phone_name} declined the Bluetooth audio connection")
        if len(acc_parts) != 3 or acc_parts[0] != "SLB_ACCEPT" or acc_parts[1] != nonce:
            raise ValueError("Bluetooth authorization rejected")

        # Verify SLB_ACCEPT signature matches same phone_mod
        _helper_json([
            "--verify-and-wrap",
            phone_mod,
            base64.b64encode(("SLB_ACCEPT|" + nonce).encode("utf-8")).decode("ascii"),
            acc_parts[2],
            base64.b64encode(b"0").decode("ascii"),
        ])

        self.sock.sendall((wrapped["keyLine"] + "\n").encode("utf-8"))
        cap_line = _read_line(self.sock, timeout_s=10.0)
        if not cap_line.startswith("SLB_CAP|"):
            raise ValueError("Missing SLB_CAP capabilities")
        self.phone_caps = json.loads(cap_line[8:])
        self.phone_name = phone_name
        self.phone_fingerprint = wrapped["phoneFp"]

        sess_cfg = {
            "rate": rate,
            "frame_ms": frame_ms,
            "codec": "opus" if codec_id == CODEC_OPUS else "pcm",
            "bitrate": bitrate,
            "op_mode": op_mode,
        }
        self.sock.sendall(("SLB_START|" + json.dumps(sess_cfg) + "\n").encode("utf-8"))

        self.session_id = session_id
        self.gcm = Aes256Gcm(aes_key)
        self.write_lock = threading.Lock()
        self.gcm_lock = threading.Lock()
        self.seq_tx = 0
        self.packets_sent = 0
        self.bytes_sent = 0
        self.closed = False
        self.control_rx = queue.Queue(maxsize=64)

        self.sock.settimeout(0.5)
        self._rx_thread = threading.Thread(target=self._rx_loop, daemon=True)
        self._rx_thread.start()

    def _send_encrypted(self, msg_type, seq, target_us, payload, codec_id=0, flags=0):
        if self.closed:
            return
        header = SLB1_HEADER.pack(msg_type & 0xFF, codec_id & 0xFF, self.session_id, seq & 0xFFFFFFFF, int(target_us), flags & 0xFF)
        nonce = self.session_id + struct.pack("!I", seq & 0xFFFFFFFF)
        with self.gcm_lock:
            sealed = self.gcm.seal(nonce, payload, aad=header)
        frame = header + sealed
        pkt = struct.pack("!H", len(frame)) + frame
        with self.write_lock:
            if not self.closed:
                self.sock.sendall(pkt)
                self.bytes_sent += len(pkt)

    def send_audio(self, seq, target_us, payload, codec_id=CODEC_OPUS, flags=0):
        self._send_encrypted(TYPE_AUDIO, seq, target_us, payload, codec_id=codec_id, flags=flags)
        self.packets_sent += 1

    def send_control(self, message):
        seq = (0x80000000 | (self.seq_tx & 0x7FFFFFFF))
        self.seq_tx += 1
        self._send_encrypted(TYPE_CONTROL, seq, 0, message.encode("utf-8"))

    def poll_control(self):
        try:
            return self.control_rx.get_nowait()
        except queue.Empty:
            return None

    def _rx_exact(self, n):
        buf = bytearray()
        while len(buf) < n and not self.closed:
            try:
                part = self.sock.recv(n - len(buf))
            except socket.timeout:
                continue
            if not part:
                raise EOFError("Bluetooth closed")
            buf.extend(part)
        if len(buf) < n:
            raise EOFError("Bluetooth closed")
        return bytes(buf)

    def _rx_loop(self):
        while not self.closed:
            try:
                fl_bytes = self._rx_exact(2)
                flen, = struct.unpack("!H", fl_bytes)
                if flen < SLB1_HEADER.size + 16 or flen > 4096:
                    continue
                frame = self._rx_exact(flen)
                hdr = frame[: SLB1_HEADER.size]
                msg_type, _codec, sid, seq, _target, _flags = SLB1_HEADER.unpack(hdr)
                if sid != self.session_id:
                    continue
                nonce = sid + struct.pack("!I", seq & 0xFFFFFFFF)
                with self.gcm_lock:
                    pt = self.gcm.open(nonce, frame[SLB1_HEADER.size :], aad=hdr)
                text = pt.decode("utf-8", errors="replace").strip()
                if msg_type == TYPE_PROBE and text.startswith("PROBE "):
                    parts = text.split()
                    if len(parts) >= 3:
                        t_recv = time.monotonic_ns() // 1000
                        pong = f"PONG {parts[1]} {parts[2]} {t_recv} {time.monotonic_ns() // 1000}".encode("utf-8")
                        self._send_encrypted(TYPE_PONG, seq, 0, pong)
                elif msg_type == TYPE_CONTROL and text:
                    try:
                        self.control_rx.put_nowait(text)
                    except queue.Full:
                        pass
            except (EOFError, OSError, ValueError):
                break
        self.closed = True

    def close(self):
        if not self.closed:
            try:
                self.send_control("BYE")
            except Exception:
                pass
        self.closed = True
        try:
            self.sock.close()
        except OSError:
            pass
        with self.gcm_lock:
            self.gcm.close()
