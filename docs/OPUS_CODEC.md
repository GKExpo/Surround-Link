# SurroundLink Opus Audio Codec Integration (`v0.3.0`)

## 1. Design Rationale
Uncompressed `48000 Hz` mono `PCM16` streaming consumes `768 kbps` (`480 B` per `5 ms` frame, `960 B` per `10 ms` frame). Over lossy or congested Wi-Fi, Phone Hotspot, or Bluetooth Classic RFCOMM links, compressed **Opus** preserves crisp rear surround fidelity at `64–128 kbps` while fitting comfortably inside `<= 1100 B` non-fragmented UDP datagrams with Packet Loss Concealment (PLC).

## 2. Implementation Architecture
- **Windows Host Encoder (`windows/opus_codec.py`):**
  - `ctypes` bindings over standalone Xiph `libopus-0.dll` (`libopus 1.6.1`, bundled at `engine/opus/libopus-0.dll`, BSD 3-Clause license in `notices/Opus.txt`).
  - Uses `OPUS_APPLICATION_RESTRICTED_LOWDELAY` by default (`OPUS_SIGNAL_MUSIC`, complexity `5`, default `96 kbps`, 48 kHz mono) for minimal `2.50 ms` (`120` samples) algorithmic lookahead.
  - Supports `OPUS_APPLICATION_AUDIO` with in-band FEC (`OPUS_SET_INBAND_FEC_REQUEST`) when higher loss resilience outweighs `4.0 ms` extra lookahead.
- **Android Native Decoder (`android/app/src/main/cpp/OpusCodec.cpp` + `audio/OpusCodec.java`):**
  - Statically compiles Xiph `libopus 1.5.2` with Android NDK `27.0.12077973` / CMake (`-O2` optimization, 16 KB aligned `libsurroundlink_native.so` for Android 16).
  - JNI entry points: `nativeCreateDecoder`, `nativeDestroyDecoder`, `nativeDecode(..., decodeFec)`, and `nativeGetVersion`.
  - **Packet Loss Concealment (PLC):** Inside `Receiver.java` (`streamTransport`), sequence gaps of `1..3` missing packets invoke `opus.decodePlc(decodedPcm, frameSamples)` so micro-drops remain smooth without ring starvation.

## 3. Verified Windows Codec Micro-Benchmarks (`opus_codec.py`)
Measured directly on the Dell G15 5530 (`Windows 11 x64`, `libopus 1.6.1`):

| Profile | Frame Size | Bitrate | Lookahead | Avg Packet Size | PCM16 Equivalence | Avg Encode+Decode CPU |
|---|---:|---:|---:|---:|---:|---:|
| `RESTRICTED_LOWDELAY` | 5 ms (240 samples) | 96 kbps | 120 samples (**2.50 ms**) | **61 B** | 480 B (7.9x smaller) | **77.4 µs** |
| `RESTRICTED_LOWDELAY` | 10 ms (480 samples) | 96 kbps | 120 samples (**2.50 ms**) | **121 B** | 960 B (7.9x smaller) | **53.4 µs** |
| `AUDIO` + In-Band FEC | 10 ms (480 samples) | 96 kbps | 312 samples (**6.50 ms**) | **121 B** | 960 B (7.9x smaller) | **68.1 µs** |
| `RESTRICTED_LOWDELAY` | 10 ms (480 samples) | 64 kbps | 120 samples (**2.50 ms**) | **81 B** | 960 B (11.9x smaller) | **31.7 µs** |

## 4. Codec Selection Policy
- **`Auto` / Wi-Fi LAN & Hotspot:** Negotiates **PCM16** by default when Wi-Fi bandwidth is healthy (`0.0 ms` codec algorithmic delay), or **Opus 5 ms** when selected in **Connectivity -> Audio codec**.
- **Bluetooth Classic RFCOMM:** Selects **Opus** first (`bitrate=96000`) to fit cleanly within RFCOMM RF channel throughput with AES-256-GCM framing, keeping PCM16 fallback available if `libopus` is absent.
