"""Opt-in Dell output test. Plays a quiet 880 Hz stereo cue for 0.4 s."""
import array
import math
import subprocess
import sys
import threading
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "windows"))
from front import Front
from host import ROOT, read_exact, rear, now

def main():
    capture = subprocess.Popen([ROOT / "build/Capture.exe"], stdout=subprocess.PIPE)
    recorded = bytearray()
    def collect():
        while True:
            data = capture.stdout.read(4096)
            if not data:
                return
            recorded.extend(data)

    try:
        rate = int.from_bytes(read_exact(capture.stdout, 4), "little")
        reader = threading.Thread(target=collect, daemon=True)
        reader.start()
        block = rate // 100
        with Front(rate) as front:
            start = now() + 30000
            for chunk in range(40):
                samples = array.array("h")
                for i in range(block):
                    v = round(350 * math.sin(2 * math.pi * 880 * (chunk * block + i) / rate))
                    samples.extend((v, -v))
                front.enqueue(samples.tobytes(), 1, start + chunk * 10000)
            front.drain()
        time.sleep(.15)
    finally:
        capture.terminate()
        capture.wait()
    reader.join(2)
    capture.stdout.close()
    samples = array.array("h", rear(recorded[:len(recorded)//4*4], 1, 1))
    # Quadrature measurement avoids relying on the phase of the capture clock.
    size = rate // 20
    peak = 0
    for pos in range(0, len(samples) - size + 1, size):
        segment = samples[pos:pos + size]
        a = sum(v * math.cos(2*math.pi*880*i/rate) for i, v in enumerate(segment))
        b = sum(v * math.sin(2*math.pi*880*i/rate) for i, v in enumerate(segment))
        peak = max(peak, round(2 * math.hypot(a, b) / size))
    print(f"WASAPI {rate} Hz; {len(samples)} captured frames; rear 880 Hz peak amplitude {peak}/32768")
    if peak < 10:
        raise SystemExit("Expected cue not detected")

if __name__ == "__main__":
    main()
