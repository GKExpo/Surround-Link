"""Process supervisor wrapper for low-latency WASAPI FrontRenderer.exe."""
import os
import queue
import struct
import subprocess
import threading
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def find_front_renderer_exe():
    for cand in (ROOT / "build" / "FrontRenderer.exe", ROOT / "engine" / "build" / "FrontRenderer.exe"):
        if cand.exists():
            return cand
    return None


class FrontRendererProcess:
    """Pipes stereo PCM16 frames and real-time delay/gain updates to FrontRenderer.exe."""

    def __init__(self, device_id=None, rate=48000, delay_ms=0.0, gain=1.0):
        exe = find_front_renderer_exe()
        if exe is None:
            raise FileNotFoundError("FrontRenderer.exe not found")
        cmd = [str(exe), "--framed", "--rate", str(rate), "--delay-ms", f"{delay_ms:.1f}", "--gain", f"{gain:.3f}"]
        if device_id:
            cmd.extend(["--device", device_id])
        self.proc = subprocess.Popen(cmd, stdin=subprocess.PIPE, stderr=subprocess.PIPE)
        self.q = queue.Queue(maxsize=48)
        self.closed = False
        self.delay_ms = float(delay_ms)
        self.reported_delay_ms = float(delay_ms)
        self.gain = float(gain)
        self.hw_latency_ms = 22.0
        self.period_ms = 10.0
        self.buffer_ms = 22.0
        self.occ_ms = 0.0
        self.underruns = 0
        self._meta_ready = threading.Event()
        self._err_thread = threading.Thread(target=self._read_stderr, daemon=True)
        self._err_thread.start()
        self._meta_ready.wait(timeout=2.5)
        self._tx_thread = threading.Thread(target=self._writer, daemon=True)
        self._tx_thread.start()

    def _read_stderr(self):
        try:
            for raw in iter(self.proc.stderr.readline, b""):
                line = raw.decode("utf-8", errors="replace").strip()
                if line.startswith("FRONT_META ") or line.startswith("FRONT_STATS "):
                    for tok in line.split()[1:]:
                        if "=" in tok:
                            k, v = tok.split("=", 1)
                            try:
                                fv = float(v)
                                if k == "hw_latency_ms":
                                    self.hw_latency_ms = fv
                                elif k == "period_ms":
                                    self.period_ms = fv
                                elif k == "buf_ms":
                                    self.buffer_ms = fv
                                elif k == "occ_ms":
                                    self.occ_ms = fv
                                elif k == "delay_ms":
                                    self.reported_delay_ms = fv
                                elif k == "underruns":
                                    self.underruns = int(fv)
                            except ValueError:
                                pass
                    if line.startswith("FRONT_META "):
                        self._meta_ready.set()
        except OSError:
            pass
        finally:
            self._meta_ready.set()

    def _writer(self):
        try:
            while not self.closed:
                item = self.q.get()
                if item is None:
                    break
                pcm, delay_ms, gain = item
                hdr = struct.pack("<iii", len(pcm), int(round(delay_ms * 10.0)), int(round(gain * 32768.0)))
                self.proc.stdin.write(hdr + pcm)
                self.proc.stdin.flush()
        except (OSError, BrokenPipeError, ValueError):
            self.closed = True

    def __enter__(self):
        return self

    def update(self, delay_ms=None, gain=None):
        if delay_ms is not None:
            self.delay_ms = max(0.0, min(500.0, float(delay_ms)))
        if gain is not None:
            self.gain = max(0.0, min(1.5, float(gain)))

    def enqueue(self, pcm_bytes, gain=None, _unused_target=None):
        if self.closed:
            return
        g = self.gain if gain is None else max(0.0, min(1.5, float(gain)))
        item = (pcm_bytes, self.delay_ms, g)
        try:
            self.q.put_nowait(item)
        except queue.Full:
            try:
                self.q.get_nowait()
            except queue.Empty:
                pass
            try:
                self.q.put_nowait(item)
            except queue.Full:
                pass

    def drain(self):
        if not self.closed:
            try:
                hdr = struct.pack("<iii", -1, int(round(self.delay_ms * 10.0)), int(round(self.gain * 32768.0)))
                self.q.put(None, timeout=1.0)
                self._tx_thread.join(timeout=2.0)
                self.proc.stdin.write(hdr)
                self.proc.stdin.flush()
            except (OSError, queue.Full):
                pass
            try:
                self.proc.wait(timeout=3.0)
            except subprocess.TimeoutExpired:
                pass

    def __exit__(self, *_):
        self.closed = True
        try:
            self.q.put_nowait(None)
        except queue.Full:
            pass
        if self.proc.poll() is None:
            try:
                self.proc.terminate()
                self.proc.wait(timeout=1.5)
            except (OSError, subprocess.TimeoutExpired):
                try:
                    self.proc.kill()
                except OSError:
                    pass
