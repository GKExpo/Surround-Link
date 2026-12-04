"""Acoustic chirp/impulse synthesis and FFT cross-correlation calibration."""
import array
import cmath
import math
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

try:
    import numpy as _np
except ImportError:
    _np = None


def generate_chirp(rate=48000, duration_s=0.045, f0=650.0, f1=4200.0, amplitude=0.35):
    """Generate a windowed logarithmic sine sweep (mono float list in -1..1)."""
    count = max(64, int(round(rate * duration_s)))
    k = math.log(f1 / f0) / duration_s
    fade = max(8, int(round(count * 0.12)))
    out = []
    for n in range(count):
        t = n / rate
        phase = 2.0 * math.pi * f0 * (math.exp(k * t) - 1.0) / k
        env = 1.0
        if n < fade:
            env = 0.5 * (1.0 - math.cos(math.pi * n / fade))
        elif count - n <= fade:
            env = 0.5 * (1.0 - math.cos(math.pi * (count - 1 - n) / max(1, fade - 1)))
        out.append(amplitude * env * math.sin(phase))
    return out


def floats_to_stereo_pcm16(mono_floats, left_gain=1.0, right_gain=1.0):
    """Convert mono [-1, 1] samples into interleaved stereo PCM16 bytes."""
    arr = array.array("h", [0] * (len(mono_floats) * 2))
    for i, s in enumerate(mono_floats):
        l = int(round(max(-1.0, min(1.0, s * left_gain)) * 32767.0))
        r = int(round(max(-1.0, min(1.0, s * right_gain)) * 32767.0))
        arr[2 * i] = l
        arr[2 * i + 1] = r
    return arr.tobytes()


def floats_to_stereo_pcm16_out_of_phase(mono_floats):
    """Put opposing polarity on L and R so (L - R)/2 and (L + R)/2 separate cleanly."""
    return floats_to_stereo_pcm16(mono_floats, left_gain=1.0, right_gain=-1.0)


def read_wav_mono(path):
    """Load mono/stereo PCM16 WAV as (rate, list_of_floats)."""
    with wave.open(str(path), "rb") as w:
        ch = w.getnchannels()
        sw = w.getsampwidth()
        rate = w.getframerate()
        raw = w.readframes(w.getnframes())
    if sw != 2:
        raise ValueError("Expected 16-bit WAV")
    samples = array.array("h", raw)
    if ch == 1:
        return rate, [s / 32768.0 for s in samples]
    out = []
    for i in range(0, len(samples), ch):
        out.append(sum(samples[i : i + ch]) / (ch * 32768.0))
    return rate, out


def _fft(x):
    """Pure-Python iterative Cooley-Tukey FFT (power-of-two input length)."""
    n = len(x)
    j = 0
    a = list(x)
    for i in range(1, n):
        bit = n >> 1
        while j & bit:
            j ^= bit
            bit >>= 1
        j ^= bit
        if i < j:
            a[i], a[j] = a[j], a[i]
    length = 2
    while length <= n:
        ang = -2.0 * math.pi / length
        wlen = cmath.rect(1.0, ang)
        half = length // 2
        for i in range(0, n, length):
            w = 1.0 + 0.0j
            for k in range(half):
                u = a[i + k]
                v = a[i + k + half] * w
                a[i + k] = u + v
                a[i + k + half] = u - v
                w *= wlen
        length <<= 1
    return a


def _ifft(x):
    n = len(x)
    conj = [v.conjugate() for v in x]
    res = _fft(conj)
    return [v.conjugate() / n for v in res]


def _xcorr_full(signal, template):
    """Linear cross-correlation via FFT: corr[idx] corresponds to lag idx in signal."""
    n = len(signal)
    m = len(template)
    if _np is not None:
        size = 1 << (n + m - 1).bit_length()
        sf = _np.fft.rfft(_np.asarray(signal, dtype=_np.float64), size)
        tf = _np.fft.rfft(_np.asarray(template, dtype=_np.float64), size)
        cc = _np.fft.irfft(sf * _np.conj(tf), size)
        return cc[: max(1, n - m + 1)].tolist()

    size = 1 << (n + m - 1).bit_length()
    s_pad = [complex(v) for v in signal] + [0j] * (size - n)
    t_pad = [complex(v) for v in template] + [0j] * (size - m)
    sf = _fft(s_pad)
    tf = _fft(t_pad)
    prod = [sf[i] * tf[i].conjugate() for i in range(size)]
    cc = _ifft(prod)
    return [cc[i].real for i in range(max(1, n - m + 1))]


def find_chirp_arrival(recording, template, rate=48000, search_start_s=0.0, search_end_s=None):
    """Locate strongest chirp correlation arrival inside [search_start_s, search_end_s].

    Returns dict with sample_index, time_ms, peak, snr, valid.
    """
    start = max(0, int(round(search_start_s * rate)))
    end = len(recording) if search_end_s is None else min(len(recording), int(round(search_end_s * rate)))
    seg = recording[start:end]
    if len(seg) < len(template) + 16:
        return {"sample_index": -1, "time_ms": 0.0, "peak": 0.0, "snr": 0.0, "valid": False}

    # Subtract DC before correlation
    mean_v = sum(seg) / len(seg)
    seg = [v - mean_v for v in seg]

    # Pre-check actual signal energy above noise floor
    seg_rms = math.sqrt(sum(v * v for v in seg) / len(seg))
    if seg_rms < 1e-5:
        return {"sample_index": -1, "time_ms": 0.0, "peak": 0.0, "snr": 0.0, "valid": False}

    cc = _xcorr_full(seg, template)
    abs_cc = [abs(v) for v in cc]
    best_idx = max(range(len(abs_cc)), key=lambda i: abs_cc[i])
    peak = abs_cc[best_idx]

    # Estimate background floor excluding +/- 15 ms around peak
    excl = int(round(0.015 * rate))
    bg = [abs_cc[i] for i in range(len(abs_cc)) if abs(i - best_idx) > excl]
    if bg:
        bg_rms = math.sqrt(sum(v * v for v in bg) / len(bg))
        snr = peak / max(1e-9, bg_rms)
    else:
        snr = 0.0

    # Sub-sample parabolic refinement around peak
    frac = 0.0
    if 0 < best_idx < len(abs_cc) - 1:
        y0, y1, y2 = abs_cc[best_idx - 1], abs_cc[best_idx], abs_cc[best_idx + 1]
        denom = y0 - 2.0 * y1 + y2
        if abs(denom) > 1e-12:
            frac = max(-0.5, min(0.5, 0.5 * (y0 - y2) / denom))

    exact_sample = start + best_idx + frac
    valid = snr >= 10.0 and peak > 1e-4
    return {
        "sample_index": exact_sample,
        "time_ms": exact_sample * 1000.0 / rate,
        "peak": peak,
        "snr": snr,
        "valid": valid,
    }


def analyze_dual_chirp_recording(recording, template, rate, front_window, rear_window):
    """Compare separate front and rear chirp windows recorded on the same mic."""
    front_hit = find_chirp_arrival(recording, template, rate, front_window[0], front_window[1])
    rear_hit = find_chirp_arrival(recording, template, rate, rear_window[0], rear_window[1])
    if not front_hit["valid"] or not rear_hit["valid"]:
        return {
            "valid": False,
            "front_ms": front_hit["time_ms"],
            "rear_ms": rear_hit["time_ms"],
            "front_snr": front_hit["snr"],
            "rear_snr": rear_hit["snr"],
            "delta_ms": 0.0,
            "reason": "Microphone did not clearly detect both front and rear calibration chirps. Move devices closer or raise speaker volume.",
        }
    expected_gap_ms = (rear_window[0] - front_window[0]) * 1000.0
    # Relative rear arrival minus front arrival (positive => rear arrived later than front)
    actual_gap_ms = rear_hit["time_ms"] - front_hit["time_ms"]
    delta_ms = actual_gap_ms - expected_gap_ms
    return {
        "valid": True,
        "front_ms": front_hit["time_ms"],
        "rear_ms": rear_hit["time_ms"],
        "front_snr": front_hit["snr"],
        "rear_snr": rear_hit["snr"],
        "delta_ms": delta_ms,
        "reason": "",
    }


def measure_pair_mismatch(recording, template, rate=48000, gap_ms=1000.0):
    """Measure exact acoustic mismatch from a sample-locked CALIBRATE_PAIR recording.

    Positive delta_ms means rear arrived later than front; negative means rear arrived earlier.
    """
    total_s = len(recording) / float(rate)
    if total_s < (gap_ms / 1000.0) + 0.4:
        return {
            "valid": False,
            "front_ms": 0.0,
            "rear_ms": 0.0,
            "front_snr": 0.0,
            "rear_snr": 0.0,
            "delta_ms": 0.0,
            "reason": "Recording too short for calibration pair.",
        }

    # Front chirp is triggered ~0.20s after CALIBRATE_PAIR command -> arrives in 0.05..1.45s
    front_hit = find_chirp_arrival(recording, template, rate, 0.05, min(1.45, total_s - 0.8))
    if not front_hit["valid"]:
        return {
            "valid": False,
            "front_ms": 0.0,
            "rear_ms": 0.0,
            "front_snr": front_hit["snr"],
            "rear_snr": 0.0,
            "delta_ms": 0.0,
            "reason": "Laptop front speaker chirp was not detected clearly on the microphone.",
        }

    rear_start = (front_hit["time_ms"] + gap_ms - 520.0) / 1000.0
    rear_end = min(total_s, (front_hit["time_ms"] + gap_ms + 580.0) / 1000.0)
    rear_hit = find_chirp_arrival(recording, template, rate, max(front_hit["time_ms"] / 1000.0 + 0.25, rear_start), rear_end)
    if not rear_hit["valid"]:
        return {
            "valid": False,
            "front_ms": front_hit["time_ms"],
            "rear_ms": 0.0,
            "front_snr": front_hit["snr"],
            "rear_snr": rear_hit["snr"],
            "delta_ms": 0.0,
            "reason": "Phone rear speaker chirp was not detected clearly. Check phone volume or speaker placement.",
        }

    delta_ms = (rear_hit["time_ms"] - front_hit["time_ms"]) - gap_ms
    return {
        "valid": True,
        "front_ms": front_hit["time_ms"],
        "rear_ms": rear_hit["time_ms"],
        "front_snr": front_hit["snr"],
        "rear_snr": rear_hit["snr"],
        "delta_ms": delta_ms,
        "reason": "",
    }


def record_microphone(capture_exe, seconds=2.6, mic_device_id=None):
    """Record local microphone audio via Capture.exe --mic into temporary WAV and return (rate, samples)."""
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tf:
        wav_path = Path(tf.name)
    try:
        cmd = [str(capture_exe), "--mic", "--seconds", f"{seconds:.2f}", "--out", str(wav_path)]
        if mic_device_id:
            cmd.extend(["--device", mic_device_id])
        proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=seconds + 8)
        if proc.returncode != 0:
            raise RuntimeError(proc.stderr.decode(errors="replace").strip() or "Microphone capture failed")
        return read_wav_mono(wav_path)
    finally:
        try:
            wav_path.unlink()
        except OSError:
            pass
