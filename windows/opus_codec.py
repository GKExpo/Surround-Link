"""Opus audio encoder/decoder wrapper via ctypes against libopus-0.dll."""
import ctypes as c
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parent

OPUS_OK = 0
OPUS_APPLICATION_VOIP = 2048
OPUS_APPLICATION_AUDIO = 2049
OPUS_APPLICATION_RESTRICTED_LOWDELAY = 2051

OPUS_SET_BITRATE_REQUEST = 4002
OPUS_SET_COMPLEXITY_REQUEST = 4010
OPUS_SET_INBAND_FEC_REQUEST = 4012
OPUS_SET_PACKET_LOSS_PERC_REQUEST = 4014
OPUS_GET_LOOKAHEAD_REQUEST = 4027
OPUS_SET_SIGNAL_REQUEST = 4024
OPUS_SIGNAL_MUSIC = 3002


def _find_opus_dll():
    candidates = [
        ROOT / "opus" / "libopus-0.dll",
        ROOT / "tls" / "libopus-0.dll",
        Path(r"C:\msys64\ucrt64\bin\libopus-0.dll"),
        Path(r"C:\msys64\clang64\bin\libopus-0.dll"),
    ]
    for p in candidates:
        if p.exists():
            return p
    return None


def _load_opus():
    dll_path = _find_opus_dll()
    if dll_path is None:
        return None
    if hasattr(os, "add_dll_directory"):
        os.add_dll_directory(str(dll_path.parent))
    lib = c.CDLL(str(dll_path))
    lib.opus_get_version_string.restype = c.c_char_p
    lib.opus_strerror.argtypes = [c.c_int]
    lib.opus_strerror.restype = c.c_char_p
    lib.opus_encoder_create.argtypes = [c.c_int32, c.c_int, c.c_int, c.POINTER(c.c_int)]
    lib.opus_encoder_create.restype = c.c_void_p
    lib.opus_encoder_destroy.argtypes = [c.c_void_p]
    lib.opus_encoder_ctl.argtypes = [c.c_void_p, c.c_int]
    lib.opus_encoder_ctl.restype = c.c_int
    lib.opus_encode.argtypes = [c.c_void_p, c.POINTER(c.c_int16), c.c_int, c.c_char_p, c.c_int32]
    lib.opus_encode.restype = c.c_int32
    lib.opus_decoder_create.argtypes = [c.c_int32, c.c_int, c.POINTER(c.c_int)]
    lib.opus_decoder_create.restype = c.c_void_p
    lib.opus_decoder_destroy.argtypes = [c.c_void_p]
    lib.opus_decode.argtypes = [c.c_void_p, c.c_char_p, c.c_int32, c.POINTER(c.c_int16), c.c_int, c.c_int]
    lib.opus_decode.restype = c.c_int
    return lib


_LIB = _load_opus()


def is_available():
    return _LIB is not None


def version_string():
    return _LIB.opus_get_version_string().decode("ascii", errors="replace") if _LIB else "Unavailable"


class OpusEncoder:
    def __init__(self, sample_rate=48000, channels=1, bitrate=96000,
                 application=OPUS_APPLICATION_RESTRICTED_LOWDELAY,
                 complexity=5, inband_fec=False, loss_perc=2):
        if _LIB is None:
            raise OSError("libopus-0.dll is not available")
        err = c.c_int(0)
        self.sample_rate = sample_rate
        self.channels = channels
        self.application = application
        self._enc = _LIB.opus_encoder_create(sample_rate, channels, application, c.byref(err))
        if not self._enc or err.value != OPUS_OK:
            raise RuntimeError(f"opus_encoder_create failed: {err.value}")
        _LIB.opus_encoder_ctl(self._enc, OPUS_SET_BITRATE_REQUEST, c.c_int(bitrate))
        _LIB.opus_encoder_ctl(self._enc, OPUS_SET_COMPLEXITY_REQUEST, c.c_int(complexity))
        _LIB.opus_encoder_ctl(self._enc, OPUS_SET_SIGNAL_REQUEST, c.c_int(OPUS_SIGNAL_MUSIC))
        if inband_fec and application != OPUS_APPLICATION_RESTRICTED_LOWDELAY:
            _LIB.opus_encoder_ctl(self._enc, OPUS_SET_INBAND_FEC_REQUEST, c.c_int(1))
            _LIB.opus_encoder_ctl(self._enc, OPUS_SET_PACKET_LOSS_PERC_REQUEST, c.c_int(loss_perc))
        look = c.c_int(0)
        if _LIB.opus_encoder_ctl(self._enc, OPUS_GET_LOOKAHEAD_REQUEST, c.byref(look)) == OPUS_OK:
            self.lookahead_samples = look.value
        else:
            self.lookahead_samples = 0
        self._out = c.create_string_buffer(1500)

    @property
    def algorithmic_delay_ms(self):
        return self.lookahead_samples * 1000.0 / self.sample_rate

    def encode(self, pcm_bytes, frame_samples):
        arr = (c.c_int16 * (frame_samples * self.channels)).from_buffer_copy(pcm_bytes)
        n = _LIB.opus_encode(self._enc, arr, frame_samples, self._out, len(self._out))
        if n < 0:
            raise RuntimeError(f"opus_encode failed: {n}")
        return self._out.raw[:n]

    def close(self):
        if getattr(self, "_enc", None):
            _LIB.opus_encoder_destroy(self._enc)
            self._enc = None

    def __del__(self):
        self.close()


class OpusDecoder:
    def __init__(self, sample_rate=48000, channels=1):
        if _LIB is None:
            raise OSError("libopus-0.dll is not available")
        err = c.c_int(0)
        self.sample_rate = sample_rate
        self.channels = channels
        self._dec = _LIB.opus_decoder_create(sample_rate, channels, c.byref(err))
        if not self._dec or err.value != OPUS_OK:
            raise RuntimeError(f"opus_decoder_create failed: {err.value}")

    def decode(self, packet_bytes, frame_samples, fec=False):
        out = (c.c_int16 * (frame_samples * self.channels))()
        if packet_bytes:
            n = _LIB.opus_decode(self._dec, packet_bytes, len(packet_bytes), out, frame_samples, 1 if fec else 0)
        else:
            n = _LIB.opus_decode(self._dec, None, 0, out, frame_samples, 0)
        if n < 0:
            raise RuntimeError(f"opus_decode failed: {n}")
        return c.string_at(out, n * self.channels * 2)

    def close(self):
        if getattr(self, "_dec", None):
            _LIB.opus_decoder_destroy(self._dec)
            self._dec = None

    def __del__(self):
        self.close()
