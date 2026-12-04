# SurroundLink Performance Benchmarks (`v0.3.0`)

**Hardware Environment:**
- **Windows Host:** Dell G15 5530 (Intel Core i7-13650HX, 16 GB RAM, Windows 11 x64), `Realtek(R) Audio` speakers (`48 kHz`), Intel Smart Sound Digital Microphone (`48 kHz`), `Steam Streaming Speakers` virtual endpoint (`48 kHz`).
- **Android Companion:** Samsung Galaxy A16 5G (`SM-A166P`, Android 16), `SurroundLink` `v0.3.0` (`versionCode 4`).
- **Wireless Link:** Router-free Android Phone Hotspot (`swlan0` / Dell `Wi-Fi`), concurrent cellular internet active.

> Every metric below comes from recorded runs in this session (`v030_final_benchmarks.txt` and `v030_sync_verified.txt`). Acoustic sync and latency numbers were measured independently; human-ear confirmation remains pending.

---

## 1. Android Audio Backend & Transport Comparison (Live `Galaxy` Hardware Diagnostics)

| Configuration | Transport | Granted Backend | OS Buffer | Measured HW Latency | Est. Total Rear | Loss / OOO / Overflows | Underruns |
|---|---|---|---:|---:|---:|---:|---:|
| **`v0.2.1` Compatibility (`--op-mode compat`)** | `TLS TCP (SL02 PCM16)` | `AudioTrack/PowerSaving` | `171 ms` | **`244.2 ms`** | `290.2 ms` | `0 / 0 / 0` | `1` (`2.6/min`) |
| **Optimized `AudioTrack Low-Latency`** | `UDP AES-GCM (PCM 5 ms)` | `AudioTrack/LowLatency` | `85 ms` | **`99.2 ms`** | `157.0 ms` | `0 / 0 / 0` | `1` (`2.6/min`) |
| **`v0.3.0` `Oboe/AAudio` + `TCP 10 ms`** | `TLS TCP (SL02 PCM16)` | `Oboe/AAudio LowLatency/Shared` | **`10.7 ms`** (`512f`) | **`19.5 ms`** | `63.6 ms` (`39–46 ms` unpadded) | `0 / 0 / 0` | **`0` (`0.0/min`)** |
| **`v0.3.0` `Oboe/AAudio` + `UDP PCM 5 ms`** | `UDP AES-GCM (PCM16 5 ms)` | `Oboe/AAudio LowLatency/Shared` | **`10.7 ms`** (`512f`) | **`19.5–20.6 ms`** | `39.3–58.5 ms` | `0 / 0 / 0` | **`0` (`0.0/min`)** (steady) |
| **`v0.3.0` `Oboe/AAudio` + `UDP Opus 5 ms`** | `UDP AES-GCM (Opus 5 ms 96k)` | `Oboe/AAudio LowLatency/Shared` | **`10.7 ms`** (`512f`) | **`19.9 ms`** | `50.2 ms` | `0 / 0 / 0` | `1` (`1.5/min`) |

**Key Backend Gain:** Switching from `v0.2.1` `AudioTrack/PowerSaving` to `Oboe/AAudio LowLatency/Shared` reduces Android OS buffer by **16x (`171 -> 10.7 ms`)** and Android HAL latency by **12.5x (`244.2 -> 19.5 ms`)**.

---

## 2. Acoustic Front/Rear Synchronization (Dell Mic Dual-Chirp Measurements)

| Test Case | Before Calibration (Median / Trials) | After `CAL_OFFSET` (Median / Trials) | Front / Rear Chirp SNR |
|---|---:|---:|---|
| **Case 4: Legacy Compat (`TCP + AudioTrack PowerSaving`, Uncompensated)** | `+102.32 ms` avg (`+281.7` / `+430.3 ms` valid) | Uncompensated (`>= 100 ms` lag) | `10.3–60.9` / `10.3–57.0` |
| **Case B: `Oboe + UDP Opus 5 ms 96 kbps` (Bidirectional AutoSync)** | **`-44.75 ms`** (`-43.34`, `-45.04`, `-44.75`) | **`+16.11 ms`** (`+15.81`, `+16.44`, `+16.11`, **0.63 ms** spread) | `65–296` / `12.3–68.8` |
| **Case C: Virtual Audio `Steam Streaming Speakers` -> `Realtek` (`Oboe UDP PCM 5 ms`)** | **`-55.17 ms`** (`-55.17`, `-64.75` on high-SNR) | **`-1.04 ms`** on clean Trial 1 (`107.66` on Trial 2 `SNR 14.1` click; Trial 3 low rear SNR `9.4`) | `80.4` / `23.3` (Trial 1) |
| **Case D: `Cinema` Processed Mode (`Oboe UDP PCM 5 ms`)** | **`-43.77 ms`** (`-43.14`, `-44.54`, `-43.77`) | **`+9.01 ms`** (`+9.01`, `+11.48`, `+7.67 ms`) | `129–165` / `58.5–75.9` |

---

## 3. Opus Codec CPU & Payload Benchmarks (`libopus 1.6.1`, 48 kHz Mono, Dell G15)
- `RESTRICTED_LOWDELAY` `5 ms` @ `96 kbps`: lookahead `2.50 ms`, avg payload **`61 B`** (`7.9x` smaller than `480 B` PCM16), encode+decode **`77.4 µs`**.
- `RESTRICTED_LOWDELAY` `10 ms` @ `96 kbps`: lookahead `2.50 ms`, avg payload **`121 B`**, encode+decode **`53.4 µs`**.
- `AUDIO + In-Band FEC` `10 ms` @ `96 kbps`: lookahead `6.50 ms`, avg payload **`121 B`**, encode+decode **`68.1 µs`**.
- `RESTRICTED_LOWDELAY` `10 ms` @ `64 kbps`: lookahead `2.50 ms`, avg payload **`81 B`**, encode+decode **`31.7 µs`**.

---

## 4. Sustained Stability, Screen-Off & Internet Concurrency
- **60 s+ Screen-Off Run (`Cinema`, `Oboe UDP PCM 5 ms`):** `20,071` frames (`~100 s`), `0` overflows, `0` loss, `0` OOO, `0` late, `6` concealed callbacks, `2` underruns (`1.2/min` across lock/unlock), concurrent `TCP 443` reachability over hotspot = **`True`**.
- **Bluetooth RFCOMM Status:** `BluetoothHelper.exe --list` enumerated Windows paired devices; live RFCOMM throughput/latency benchmark pending interactive Windows<->Android OS Bluetooth pairing.
