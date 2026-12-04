"""SurroundLink foreground host. Python 3.11, Windows, no pip dependencies."""
import argparse
import array
import base64
import contextlib
import hashlib
import hmac
import ipaddress
import json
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
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

import calibration as cal
import opus_codec
from front_renderer import FrontRendererProcess, find_front_renderer_exe
from transports.base import CODEC_OPUS, CODEC_PCM
from transports.tcp_transport import TcpAudioTransport
from transports.udp_transport import UdpAudioTransport

PORT = 47832
UDP_PORT = 47833
HEADER = struct.Struct("!IqH")
DSP_MODES = ("Cinema", "Anime", "Music", "Gaming", "Mirror")
OP_MODES = ("realtime", "cinema", "gaming", "max_stability", "compat")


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
    """Per-session DSP filter, gain ramping, mute, mode, test chime, and calibration state."""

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
        self.cal_target = None  # None | "front" | "rear" | "pair"
        self.cal_pcm = b""
        self.cal_offset = 0
        self.cal_pair_pos = 0
        self.cal_pair_total = 0
        self.cal_pair_rate = 48000
        self.cal_front_start = 0
        self.cal_rear_start = 0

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

    def trigger_calibration_chirp(self, target, rate=48000):
        if target not in ("front", "rear"):
            raise ValueError("Calibration chirp target must be front or rear")
        chirp = cal.generate_chirp(rate=rate, duration_s=0.045, f0=650.0, f1=4200.0, amplitude=0.65)
        pcm = array.array("h", [int(round(max(-1.0, min(1.0, s)) * 32767.0)) for s in chirp]).tobytes()
        with self.lock:
            self.cal_target = target
            self.cal_pcm = pcm
            self.cal_offset = 0

    def trigger_calibration_pair(self, rate=48000, gap_ms=1000):
        chirp = cal.generate_chirp(rate=rate, duration_s=0.045, f0=650.0, f1=4200.0, amplitude=0.78)
        pcm = array.array("h", [int(round(max(-1.0, min(1.0, s)) * 32767.0)) for s in chirp]).tobytes()
        with self.lock:
            self.cal_target = "pair"
            self.cal_pcm = pcm
            self.cal_pair_rate = rate
            self.cal_pair_pos = 0
            self.cal_front_start = int(round(0.20 * rate))
            self.cal_rear_start = self.cal_front_start + int(round((gap_ms / 1000.0) * rate))
            self.cal_pair_total = self.cal_rear_start + int(round(1.00 * rate))

    def pop_calibration_chunks(self, samples):
        """Return (front_mono_or_none, rear_mono_or_none) if a calibration run is active."""
        with self.lock:
            if self.cal_target == "pair":
                p0 = self.cal_pair_pos
                p1 = p0 + samples
                chirp_samples = len(self.cal_pcm) // 2
                f_arr = bytearray(samples * 2)
                r_arr = bytearray(samples * 2)
                for idx_offset, start_sample, dst in (
                    (0, self.cal_front_start, f_arr),
                    (0, self.cal_rear_start, r_arr),
                ):
                    ov0 = max(p0, start_sample)
                    ov1 = min(p1, start_sample + chirp_samples)
                    if ov1 > ov0:
                        s_src = (ov0 - start_sample) * 2
                        s_dst = (ov0 - p0) * 2
                        cnt = (ov1 - ov0) * 2
                        dst[s_dst : s_dst + cnt] = self.cal_pcm[s_src : s_src + cnt]
                self.cal_pair_pos = p1
                if self.cal_pair_pos >= self.cal_pair_total:
                    self.cal_target = None
                    self.cal_pcm = b""
                    self.cal_pair_pos = 0
                return bytes(f_arr), bytes(r_arr)

            if self.cal_target not in ("front", "rear") or not self.cal_pcm:
                return None, None
            need_bytes = samples * 2
            end = min(len(self.cal_pcm), self.cal_offset + need_bytes)
            chunk = self.cal_pcm[self.cal_offset : end]
            self.cal_offset = end
            target = self.cal_target
            if self.cal_offset >= len(self.cal_pcm):
                self.cal_target = None
                self.cal_pcm = b""
                self.cal_offset = 0
            if len(chunk) < need_bytes:
                chunk += b"\x00" * (need_bytes - len(chunk))
            silence = b"\x00" * need_bytes
            return (chunk, silence) if target == "front" else (silence, chunk)

    def has_calibration(self):
        with self.lock:
            return self.cal_target is not None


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


def compute_auto_front_delay(front_hw_ms, rear_hw_ms, rear_ring_target_ms, rtt_ms,
                             codec_ms, cal_offset_ms, user_delay_ms, auto_sync=True):
    """Split user delay & hardware/acoustic differential across controlled Front and Rear paths.

    Returns (front_delay_ms, rear_extra_delay_ms, est_front_ms, est_rear_ms).
    """
    est_rear_base = (max(0.0, rtt_ms) * 0.5) + max(0.0, codec_ms) + max(0.0, rear_ring_target_ms) + max(0.0, rear_hw_ms)
    if not auto_sync:
        f_delay = max(0.0, min(500.0, float(-user_delay_ms)))
        r_extra = max(0, min(500, int(user_delay_ms)))
        return f_delay, r_extra, front_hw_ms + f_delay, est_rear_base + r_extra

    net_comp = (est_rear_base - front_hw_ms) + cal_offset_ms - user_delay_ms
    if net_comp >= 0.0:
        f_delay = min(500.0, net_comp)
        r_extra = 0
    else:
        f_delay = 0.0
        r_extra = min(500, int(round(-net_comp)))
    return f_delay, r_extra, front_hw_ms + f_delay, est_rear_base + r_extra


def read_exact(stream, count):
    data = bytearray()
    while len(data) < count:
        part = stream.read(count - len(data))
        if not part:
            raise EOFError("Stream closed")
        data.extend(part)
    return bytes(data)


def find_capture_exe():
    for cand in (ROOT / "build" / "Capture.exe", ROOT / "engine" / "build" / "Capture.exe"):
        if cand.exists():
            return cand
    raise FileNotFoundError("Capture.exe not found")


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
def source(args, frame_ms=10, stop_event=None):
    if args.wav:
        with wave.open(args.wav, "rb") as wav:
            if wav.getnchannels() != 2 or wav.getsampwidth() != 2:
                raise ValueError("Select stereo 16-bit PCM WAV")
            yield wav.getframerate(), wav.readframes
    else:
        cmd = [str(find_capture_exe()), "--buffer-ms", "15" if frame_ms <= 5 else "20"]
        cap_dev = getattr(args, "capture_device", None)
        if cap_dev:
            cmd.extend(["--device", cap_dev])
        proc = subprocess.Popen(cmd, stdout=subprocess.PIPE)
        try:
            rate, = struct.unpack("<I", read_exact(proc.stdout, 4))
            block_bytes = max(40, (rate * frame_ms) // 1000) * 4
            chunks = queue.Queue(maxsize=8 if frame_ms <= 5 else 12)
            closed = threading.Event()

            def pump():
                try:
                    while not closed.is_set() and not (stop_event and stop_event.is_set()):
                        block = read_exact(proc.stdout, block_bytes)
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


def clock_probes(stream):
    for _ in range(5):
        if read_exact(stream, 1) != b"\x01":
            raise ValueError("Invalid clock probe")
        received = now()
        stream.write(struct.pack("!qq", received, now()))


def handshake(stream, token):
    """Legacy SL01 handshake helper retained for backward compatibility & tests."""
    if not hmac.compare_digest(read_exact(stream, 20), b"SL01" + token):
        raise ValueError("Pairing failed")
    stream.write(b"OK")
    clock_probes(stream)


def _mono_to_stereo(mono_bytes):
    src = array.array("h", mono_bytes)
    dst = array.array("h", [0] * (len(src) * 2))
    for i, s in enumerate(src):
        dst[2 * i] = s
        dst[2 * i + 1] = s
    return dst.tobytes()


def stream_session(transport, args, dsp, rate, read_src, front_dev, controlled_front,
                   codec_id, frame_ms, enc=None, stop_event=None):
    """Unified low-latency audio + sync loop across TCP, UDP, and Bluetooth transports."""
    frames = max(40, (rate * frame_ms) // 1000)
    desktop = getattr(args, "desktop", False)
    if desktop:
        print(f"STREAM {rate} Hz · {transport.name} · {'Opus' if codec_id == CODEC_OPUS else 'PCM'} · {frame_ms} ms · {dsp.mode}", flush=True)

    with contextlib.ExitStack() as stack:
        front = None
        front_is_renderer = False
        if controlled_front:
            if getattr(args, "wav", None) and not getattr(args, "front_device", None) and find_front_renderer_exe() is None:
                from front import Front
                front = stack.enter_context(Front(rate))
            elif find_front_renderer_exe() is not None and (front_dev or getattr(args, "wav", None)):
                if front_dev and getattr(args, "capture_device", None) == front_dev:
                    raise ValueError("Feedback-loop protection: Front output device cannot match capture endpoint")
                front = stack.enter_context(FrontRendererProcess(device_id=front_dev, rate=rate, delay_ms=0.0, gain=args.front))
                front_is_renderer = True
            elif getattr(args, "wav", None):
                from front import Front
                front = stack.enter_context(Front(rate))

        seq = 0
        origin = now()
        loopback_origin = None
        loopback_seq = 0
        last_wall = 0
        rear_hw_ms = 20.0
        rear_ring_target_ms = 25.0
        rear_occ_ms = 0.0
        rear_und = 0
        rtt_ms = 3.0
        codec_ms = enc.algorithmic_delay_ms if enc is not None else 0.0
        last_sent_r_extra = -1
        silence_stereo = b"\x00" * (frames * 4)

        try:
            import ctypes
            ctypes.windll.winmm.timeBeginPeriod(1)
            timer_boost = True
        except Exception:
            timer_boost = False

        try:
            while not (stop_event and stop_event.is_set()):
                # Consume any async control reports from Android (LATENCY_REPORT)
                while True:
                    ctrl_msg = transport.poll_control()
                    if not ctrl_msg:
                        break
                    if ctrl_msg.startswith("LATENCY_REPORT "):
                        for tok in ctrl_msg.split()[1:]:
                            if "=" in tok:
                                k, v = tok.split("=", 1)
                                try:
                                    if k == "hw_ms":
                                        rear_hw_ms = float(v)
                                    elif k == "ring_target_ms":
                                        rear_ring_target_ms = float(v)
                                    elif k == "ring_occ_ms":
                                        rear_occ_ms = float(v)
                                    elif k == "underruns":
                                        rear_und = int(float(v))
                                    elif k == "rtt_ms":
                                        rtt_ms = float(v)
                                except ValueError:
                                    pass
                        if hasattr(transport, "rtt_ms"):
                            pass

                front_hw_ms = front.hw_latency_ms if front_is_renderer else (35.0 if front else 0.0)
                f_delay, r_extra, est_f, est_r = compute_auto_front_delay(
                    front_hw_ms=front_hw_ms,
                    rear_hw_ms=rear_hw_ms,
                    rear_ring_target_ms=rear_ring_target_ms,
                    rtt_ms=rtt_ms,
                    codec_ms=codec_ms,
                    cal_offset_ms=getattr(args, "cal_offset", 0.0),
                    user_delay_ms=args.delay,
                    auto_sync=getattr(args, "auto_sync", True) and controlled_front,
                )
                if front_is_renderer:
                    front.update(delay_ms=f_delay, gain=args.front)
                if r_extra != last_sent_r_extra and not isinstance(transport, TcpAudioTransport):
                    transport.send_control(
                        f"SYNC_STATE controlled={1 if controlled_front else 0} front_hw={front_hw_ms:.2f} front_delay={f_delay:.1f} rear_delay={r_extra}"
                    )
                    last_sent_r_extra = r_extra

                if (dsp.has_chime() or dsp.has_calibration()) and not getattr(args, "wav", None):
                    stereo = read_src(frames, timeout=0.01) if "timeout" in read_src.__code__.co_varnames else read_src(frames)
                    if stereo is None:
                        stereo = silence_stereo
                else:
                    stereo = read_src(frames)

                if stereo is None:
                    loopback_origin = None
                    if desktop and seq % 10 == 0:
                        print("LEVEL 0.000 0.000", flush=True)
                    if isinstance(transport, TcpAudioTransport):
                        transport.send_probe_marker(seq)
                        clock_probes(transport.stream if transport.stream is not None else _TcpStream(transport.conn))
                    elif seq % 50 == 0:
                        transport.send_control(
                            f"SYNC_STATE controlled={1 if controlled_front else 0} front_hw={front_hw_ms:.2f} front_delay={f_delay:.1f} rear_delay={r_extra}"
                        )
                        last_sent_r_extra = r_extra
                    continue

                if isinstance(transport, TcpAudioTransport) and seq and seq % 1000 == 0:
                    transport.send_probe_marker(seq)
                    clock_probes(transport.stream if transport.stream is not None else _TcpStream(transport.conn))

                if not stereo:
                    if front:
                        front.drain()
                    return

                frame_us = frames * 1000000 // rate
                wall = now()
                if getattr(args, "wav", None):
                    timestamp = origin + seq * frame_us
                    time.sleep(max(0, (timestamp - wall) / 1e6))
                    base_us = 100000
                    front_target = timestamp + base_us + (max(0, -args.delay) * 1000)
                    rear_target = timestamp + base_us + (r_extra * 1000)
                else:
                    if loopback_origin is None or (wall - last_wall) > 150000:
                        loopback_origin = wall - frame_us
                        loopback_seq = 0
                    else:
                        loopback_seq += 1
                    last_wall = wall
                    timestamp = loopback_origin + loopback_seq * frame_us
                    front_target = timestamp + int(f_delay * 1000)
                    rear_target = timestamp + (r_extra * 1000)

                # Optional calibration chirp isolation (front & rear strictly separated)
                cal_front, cal_rear = dsp.pop_calibration_chunks(frames)
                if cal_front is not None:
                    front_pcm = _mono_to_stereo(cal_front)
                    pcm = cal_rear
                else:
                    front_pcm = stereo
                    with dsp.lock:
                        mode = dsp.mode
                    pcm = process_rear(stereo, mode, args.intensity, args.rear, dsp, rate=rate)

                payload = enc.encode(pcm, frames) if (enc is not None and codec_id == CODEC_OPUS) else pcm
                transport.send_audio(seq, rear_target, payload, codec_id=codec_id)

                if front:
                    if front_is_renderer:
                        front.enqueue(front_pcm, gain=args.front)
                    else:
                        front.enqueue(front_pcm, args.front, front_target)

                seq += 1
                if desktop and seq % 10 == 0:
                    f_rms = pcm_rms(front_pcm)
                    r_rms = pcm_rms(pcm)
                    print(f"LEVEL {f_rms:.3f} {r_rms:.3f}", flush=True)
                if desktop and seq % 50 == 0:
                    if not isinstance(transport, TcpAudioTransport):
                        transport.send_control(
                            f"SYNC_STATE controlled={1 if controlled_front else 0} front_hw={front_hw_ms:.2f} front_delay={f_delay:.1f} rear_delay={r_extra}"
                        )
                        last_sent_r_extra = r_extra
                    f_occ = front.occ_ms if front_is_renderer else 0.0
                    f_und = front.underruns if front_is_renderer else 0
                    print(
                        f"SYNC_STATUS controlled={1 if controlled_front else 0} front_hw={front_hw_ms:.1f} front_delay={f_delay:.1f} "
                        f"rear_delay={r_extra} front_occ={f_occ:.1f} front_und={f_und} rear_hw={rear_hw_ms:.1f} rear_ring={rear_ring_target_ms:.0f} "
                        f"rear_occ={rear_occ_ms:.1f} rear_und={rear_und} codec_ms={codec_ms:.1f} "
                        f"est_front={est_f:.1f} est_rear={est_r:.1f} transport={transport.name}",
                        flush=True,
                    )
                if desktop and seq % 100 == 0:
                    print(f"STREAM {rate} Hz · {seq} frames transmitted · {dsp.mode} · {transport.name}", flush=True)
        finally:
            if timer_boost:
                try:
                    ctypes.windll.winmm.timeEndPeriod(1)
                except Exception:
                    pass


class _TcpStream:
    def __init__(self, conn):
        self.conn = conn

    def read(self, count):
        buf = bytearray()
        while len(buf) < count:
            part = self.conn.recv(count - len(buf))
            if not part:
                return bytes(buf)
            buf.extend(part)
        return bytes(buf)

    def write(self, data):
        self.conn.sendall(data)


def session(conn, token, args, dsp=None, stop_event=None):
    """Handle one TLS TCP control/stream client connection (SL01 or SL02)."""
    if dsp is None:
        dsp = DspState(mode=getattr(args, "mode", "Gaming"))
    dsp.reset_filters()
    try:
        reader_cm = conn.makefile("rb", buffering=0)
    except TypeError:
        reader_cm = conn.makefile("rb")
    with reader_cm as reader:
        class Wire:
            read = reader.read
            write = conn.sendall

        stream = Wire()
        auth = read_exact(stream, 20)
        proto = auth[:4]
        if proto not in (b"SL01", b"SL02") or not hmac.compare_digest(auth[4:], token):
            raise ValueError("Pairing failed")
        stream.write(b"OK")
        clock_probes(stream)

        controlled_front = (getattr(args, "routing", "loopback") == "controlled") or bool(getattr(args, "wav", None))
        if proto == b"SL01":
            # Legacy v0.2.1 TCP PCM compatibility path
            src_ctx = source(args) if stop_event is None else source(args, stop_event=stop_event)
            with src_ctx as (rate, read_src):
                if not 8000 <= rate <= 192000:
                    raise ValueError("Unsupported sample rate")
                stream.write(struct.pack("!I", rate))
                tp = TcpAudioTransport(conn, frame_mode="sl01", stream=stream)
                stream_session(tp, args, dsp, rate, read_src, getattr(args, "front_device", None),
                               controlled_front, CODEC_PCM, 10, None, stop_event)
            return

        # SL02 negotiated capability exchange
        cap_len, = struct.unpack("!H", read_exact(stream, 2))
        if cap_len > 8192:
            raise ValueError("Invalid SL02 capability frame")
        client_caps = json.loads(read_exact(stream, cap_len).decode("utf-8"))

        req_transport = getattr(args, "transport", "auto")
        arg_op_mode = getattr(args, "op_mode", "auto")
        if arg_op_mode and arg_op_mode != "auto":
            op_mode = arg_op_mode
        else:
            op_mode = client_caps.get("op_mode") or "cinema"
        if op_mode == "compat":
            use_transport = "tcp"
        elif req_transport in ("udp", "tcp"):
            use_transport = req_transport
        else:
            use_transport = "udp" if client_caps.get("udp", True) else "tcp"

        req_codec = getattr(args, "codec", "auto")
        client_opus = bool(client_caps.get("opus", False)) and opus_codec.is_available()
        if op_mode == "compat":
            use_codec = "pcm"
        elif req_codec == "opus" and client_opus:
            use_codec = "opus"
        elif req_codec == "pcm":
            use_codec = "pcm"
        else:
            # Prefer uncompressed PCM on LAN UDP for zero algorithmic latency, or Opus when explicitly chosen/compressed
            use_codec = "opus" if (req_codec == "opus" and client_opus) else "pcm"

        req_frame_ms = getattr(args, "frame_ms", 0)
        if req_frame_ms in (5, 10):
            frame_ms = req_frame_ms
        elif op_mode in ("realtime", "cinema", "gaming") and use_transport == "udp":
            frame_ms = 5
        else:
            frame_ms = 10

        codec_id = CODEC_OPUS if use_codec == "opus" else CODEC_PCM
        enc = None
        if codec_id == CODEC_OPUS:
            bitrate = getattr(args, "opus_bitrate", 96000)
            enc = opus_codec.OpusEncoder(
                sample_rate=48000,
                channels=1,
                bitrate=bitrate,
                application=opus_codec.OPUS_APPLICATION_RESTRICTED_LOWDELAY,
            )

        try:
            with source(args, frame_ms=frame_ms, stop_event=stop_event) as (rate, read_src):
                if not 8000 <= rate <= 192000:
                    raise ValueError("Unsupported sample rate")
                if use_transport == "udp":
                    session_id = secrets.token_bytes(8)
                    udp_key = secrets.token_bytes(32)
                    peer_udp = None
                    c_port = int(client_caps.get("udp_port") or 0)
                    if c_port > 0:
                        try:
                            peer_ip = conn.getpeername()[0]
                            peer_udp = (peer_ip, c_port)
                        except OSError:
                            peer_udp = None
                    tp = UdpAudioTransport(str(args.bind), UDP_PORT, peer_udp, session_id, udp_key, conn)
                    resp = {
                        "rate": rate,
                        "transport": "udp",
                        "codec": use_codec,
                        "frame_ms": frame_ms,
                        "udp_port": tp.local_port,
                        "session_id_b64": base64.b64encode(session_id).decode("ascii"),
                        "udp_key_b64": base64.b64encode(udp_key).decode("ascii"),
                        "controlled_front": controlled_front,
                        "op_mode": op_mode,
                        "sl02_tcp": False,
                    }
                else:
                    tp = TcpAudioTransport(conn, frame_mode="sl02", stream=stream)
                    resp = {
                        "rate": rate,
                        "transport": "tcp",
                        "codec": use_codec,
                        "frame_ms": frame_ms,
                        "controlled_front": controlled_front,
                        "op_mode": op_mode,
                        "sl02_tcp": True,
                    }
                payload = json.dumps(resp).encode("utf-8")
                stream.write(struct.pack("!H", len(payload)) + payload)
                try:
                    stream_session(tp, args, dsp, rate, read_src, getattr(args, "front_device", None),
                                   controlled_front, codec_id, frame_ms, enc, stop_event)
                finally:
                    tp.close()
        finally:
            if enc is not None:
                enc.close()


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
    elif cmd == "CAL_OFFSET" and len(parts) == 2:
        try:
            args.cal_offset = max(-500.0, min(500.0, float(parts[1])))
        except ValueError:
            pass
    elif cmd == "AUTOSYNC" and len(parts) == 2:
        args.auto_sync = parts[1] == "1"
    elif cmd == "OPMODE" and len(parts) == 2:
        if parts[1] in OP_MODES:
            args.op_mode = parts[1]
    elif cmd == "CALIBRATE_CHIRP" and len(parts) == 2:
        try:
            dsp.trigger_calibration_chirp(parts[1].lower())
        except ValueError:
            pass
    elif cmd == "CALIBRATE_PAIR":
        gap = 1000
        if len(parts) == 2:
            try:
                gap = max(300, min(2000, int(parts[1])))
            except ValueError:
                pass
        dsp.trigger_calibration_pair(rate=48000, gap_ms=gap)
    elif cmd == "TEST":
        dsp.trigger_chime(rate=48000)
    elif len(parts) == 2:
        try:
            args.rear, args.intensity = gain(parts[0]), gain(parts[1])
        except (ValueError, argparse.ArgumentTypeError):
            pass
    return True


def run_bluetooth_session(args, dsp, stop_event):
    from transports.bluetooth_transport import BluetoothAudioTransport

    codec_id = CODEC_PCM if getattr(args, "codec", "auto") == "pcm" else CODEC_OPUS
    if codec_id == CODEC_OPUS and not opus_codec.is_available():
        codec_id = CODEC_PCM
    frame_ms = getattr(args, "frame_ms", 0) or 10
    bitrate = getattr(args, "opus_bitrate", 96000)

    def on_approval(name, fp, code):
        print(f"BT_APPROVAL {name} | {fp[:8]} | {code}", flush=True)

    enc = None
    if codec_id == CODEC_OPUS:
        enc = opus_codec.OpusEncoder(
            sample_rate=48000,
            channels=1,
            bitrate=bitrate,
            application=opus_codec.OPUS_APPLICATION_RESTRICTED_LOWDELAY,
        )
    try:
        tp = BluetoothAudioTransport(
            args.bt_address,
            channel=getattr(args, "bt_channel", 0),
            approval_callback=on_approval,
            op_mode=getattr(args, "op_mode", "cinema"),
            codec_id=codec_id,
            frame_ms=frame_ms,
            bitrate=bitrate,
        )
        print(f"BT_CONNECTED {tp.phone_name} | {tp.phone_fingerprint}", flush=True)
        controlled_front = (getattr(args, "routing", "loopback") == "controlled") or bool(getattr(args, "wav", None))
        try:
            with source(args, frame_ms=frame_ms, stop_event=stop_event) as (rate, read_src):
                stream_session(tp, args, dsp, rate, read_src, getattr(args, "front_device", None),
                               controlled_front, codec_id, frame_ms, enc, stop_event)
        finally:
            tp.close()
    finally:
        if enc is not None:
            enc.close()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--bind", required=False, type=ipaddress.IPv4Address, help="IPv4 address on the phone-facing adapter")
    p.add_argument("--wav", help="Controlled playback of stereo PCM16 WAV. Default: live system loopback")
    for channel in ("front", "rear", "intensity"):
        p.add_argument("--" + channel, type=gain, default=1)
    p.add_argument("--delay", type=int, choices=range(-500, 501), metavar="-500..500", default=0)
    p.add_argument("--cal-offset", type=float, default=0.0)
    p.add_argument("--mode", choices=DSP_MODES, default="Cinema")
    p.add_argument("--op-mode", choices=("auto",) + OP_MODES, default="auto")
    p.add_argument("--routing", choices=("controlled", "loopback"), default="loopback")
    p.add_argument("--capture-device", default=None)
    p.add_argument("--front-device", default=None)
    p.add_argument("--transport", choices=("auto", "udp", "tcp", "bluetooth"), default="auto")
    p.add_argument("--codec", choices=("auto", "pcm", "opus"), default="auto")
    p.add_argument("--frame-ms", type=int, choices=(0, 5, 10), default=0)
    p.add_argument("--opus-bitrate", type=int, default=96000)
    p.add_argument("--auto-sync", action="store_true", default=False)
    p.add_argument("--bt-address", default=None)
    p.add_argument("--bt-channel", type=int, default=0)
    p.add_argument("--desktop", action="store_true")
    args = p.parse_args()

    if args.transport != "bluetooth":
        if not args.bind:
            p.error("--bind is required for Wi-Fi transports")
        if args.bind.is_unspecified or args.bind.is_multicast:
            p.error("Choose one local interface address")
    else:
        if not args.bt_address:
            p.error("--bt-address is required for --transport bluetooth")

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

    if args.transport == "bluetooth":
        print(f"Host Bluetooth:{args.bt_address}\nPairing ticket: BLUETOOTH\nCtrl+C to stop.", flush=True)
        try:
            run_bluetooth_session(args, dsp, stop_event)
        except (EOFError, OSError, ValueError, RuntimeError, PermissionError) as error:
            if not stop_event.is_set():
                print("Session ended:", error, flush=True)
        return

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
