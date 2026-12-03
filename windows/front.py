"""Bounded local waveOut playback queue for controlled WAV mode."""
import array
import ctypes as c
import threading
import time
from collections import deque

class Header(c.Structure):
    _fields_ = [("data", c.c_void_p), ("length", c.c_uint32), ("recorded", c.c_uint32),
                ("user", c.c_size_t), ("flags", c.c_uint32), ("loops", c.c_uint32),
                ("next", c.c_void_p), ("reserved", c.c_size_t)]

class Format(c.Structure):
    _pack_ = 2
    _fields_ = [("tag", c.c_ushort), ("channels", c.c_ushort), ("rate", c.c_uint32),
                ("bps", c.c_uint32), ("align", c.c_ushort), ("bits", c.c_ushort), ("extra", c.c_ushort)]

def check(code):
    if code:
        raise OSError("waveOut returned %d" % code)

class Front:
    def __init__(self, rate):
        self.api = c.windll.winmm
        self.device = c.c_void_p()
        fmt = Format(1, 2, rate, rate * 4, 4, 16, 0)
        check(self.api.waveOutOpen(c.byref(self.device), -1, c.byref(fmt), 0, 0, 0))
        self.pending = deque()
        self.inflight = deque()
        self.signal = threading.Condition()
        self.closed = False
        self.error = None
        self.worker = threading.Thread(target=self.run)
        self.worker.start()

    def __enter__(self):
        return self

    def enqueue(self, data, gain, target):
        if gain != 1:
            data = array.array("h", (int(v * gain) for v in array.array("h", data))).tobytes()
        with self.signal:
            if self.error:
                raise self.error
            if len(self.pending) >= 64:
                raise OSError("Front playback queue full")
            self.pending.append((data, target))
            self.signal.notify_all()

    def reclaim(self):
        while self.inflight and self.inflight[0][1].flags & 1:
            _, header = self.inflight[0]
            check(self.api.waveOutUnprepareHeader(self.device, c.byref(header), c.sizeof(header)))
            self.inflight.popleft()

    def run(self):
        try:
            with self.signal:
                while not self.closed:
                    self.reclaim()
                    if self.pending:
                        data, target = self.pending[0]
                        delay = target / 1e6 - time.monotonic()
                        if delay <= 0:
                            if len(self.inflight) >= 64:
                                raise OSError("Windows front device stopped consuming audio")
                            buf = c.create_string_buffer(data)
                            h = Header(c.cast(buf, c.c_void_p), len(data))
                            check(self.api.waveOutPrepareHeader(self.device, c.byref(h), c.sizeof(h)))
                            self.inflight.append((buf, h))
                            check(self.api.waveOutWrite(self.device, c.byref(h), c.sizeof(h)))
                            self.pending.popleft()
                            continue
                    else:
                        delay = .005
                    self.signal.notify_all()
                    self.signal.wait(min(delay, .005))
        except Exception as error:
            with self.signal:
                self.error = error
                self.signal.notify_all()

    def drain(self):
        deadline = time.monotonic() + 3
        with self.signal:
            while self.pending or self.inflight:
                if time.monotonic() > deadline:
                    raise OSError("Timed out draining the Windows front device")
                if self.error:
                    raise self.error
                self.signal.wait(.02)

    def __exit__(self, *_):
        with self.signal:
            self.closed = True
            self.signal.notify_all()
        self.worker.join()
        self.api.waveOutReset(self.device)
        self.reclaim()
        self.api.waveOutClose(self.device)
