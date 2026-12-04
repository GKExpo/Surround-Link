# SurroundLink Bluetooth Classic RFCOMM Transport (`v0.3.0`)

## 1. Hardware Capability Audit (Dell G15 5530 & Samsung Galaxy A16 5G `SM-A166P`)
Before selecting a Bluetooth audio architecture, public platform capabilities were queried directly on the target Galaxy A16 5G (`SM-A166P`, MediaTek MT6631, Android 16) via `adb shell getprop` and on Windows via `BluetoothHelper.exe`:

| Capability | Galaxy `SM-A166P` Measured State | Architectural Implication |
|---|---|---|
| A2DP Sink (`bluetooth.profile.a2dp.sink.enabled`) | `false` | Not available via public Android APIs (phone is an A2DP Source `a2dp.source.enabled=true`, not a sink). |
| LE Audio / BAP (`bap.*`, `le_audio_enabled_by_default`) | `false` | Broadcast/Unicast LE Audio Sink/LC3 cannot be relied on across this phone + Windows stack via public APIs. |
| Classic RFCOMM Serial/SPP Sockets | **Available** (public `BluetoothServerSocket` / `AF_BLUETOOTH`) | Reliable short-range router-free transport without Wi-Fi, hotspot, rooting, or hidden APIs. |

**Why Bluetooth A2DP is NOT dual-audio front+rear:** Standard Windows A2DP acts as a single OS audio sink replacement and introduces `150–250 ms` SBC/AAC encoding/jitter latency without SurroundLink's presentation clock or application-layer authentication.

---

## 2. Implemented Bluetooth RFCOMM Protocol (`SLB1`)
SurroundLink implements **Bluetooth Classic RFCOMM** (`UUID 7f2d6e40-8a1c-4b9e-9c3d-5f1a2b3c4d5e`) alongside Wi-Fi UDP and TCP:

- **Windows Components:**
  - `windows/BluetoothHelper.cs` (`windows/build/BluetoothHelper.exe`): enumerates OS-paired devices via Win32 `BluetoothAPIs.dll` (`--list`, `--inquire`), discovers SurroundLink RFCOMM SDP channel (`--probe-rfcomm <MAC>` via WinRT/Winsock), and performs RSA-2048 signing & OAEP key wrapping (`--host-hello`, `--verify-and-wrap`) using SurroundLink's `STC.SurroundLink.Pairing.v1` key store.
  - `windows/transports/bluetooth_transport.py` (`BluetoothAudioTransport`): opens `socket.AF_BLUETOOTH` / `BTPROTO_RFCOMM`, runs mutual app-level auth (`SLB_HELLO` / `SLB_PHONE` / explicit approval or trusted auto-approve / `SLB_ACCEPT` / `SLB_KEY` -> 32-byte AES-256-GCM key + 8-byte session ID), negotiates `SLB_CAP` / `SLB_START` (default **Opus `96 kbps`**), and streams `SLB1` AEAD frames (`23 B` header + ciphertext + `16 B` GCM tag).
- **Android Components:**
  - `BluetoothServer.java`: listens via `listenUsingRfcommWithServiceRecord("SurroundLink Audio", SERVICE_UUID)`, verifies Windows RSA-2048 signatures (never trusting OS Bluetooth pairing alone), checks `Nearby.TrustCheck`, prompts user or auto-approves trusted host, and hands off to `SpeakerService` / `Receiver`.
  - `transport/BluetoothAudioTransport.java`: decrypts `SLB1` AES-256-GCM frames (`ReplayWindow` 64-packet replay protection), runs asynchronous `TYPE_PROBE`/`TYPE_PONG` RTT probes, parses `SYNC_STATE` (`rear_delay`), emits `LATENCY_REPORT`, and handles screen-off Foreground Service playback.
  - `MainActivity.kt` & `AndroidManifest.xml`: requests runtime `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE` (Android 12+) and provides an explicit Bluetooth RFCOMM listener toggle.

---

## 3. Security Guarantee
SurroundLink **never trusts OS Bluetooth pairing alone**. Every RFCOMM connection performs SurroundLink's mutual RSA-2048 identity exchange, displays an 8-character approval code unless the Windows key fingerprint is explicitly marked Trusted, and encrypts all audio + control frames with fresh per-session **AES-256-GCM** keys + sequence replay windows.

---

## 4. Verification Status & Current Limitation
- **Verified:**
  - `BluetoothHelper.exe` compiled and executed cleanly on Dell G15 5530 (`--list` returned paired `FT_38123_3E02` and `CMF Buds 2a`).
  - `BluetoothAudioTransport.py`, `BluetoothServer.java`, and `BluetoothAudioTransport.java` compiled and integrated into both desktop/mobile applications.
- **Pending Owner Action (Hardware RFCOMM Audio Benchmark):**
  - `BluetoothHelper.exe --list` showed that Galaxy `SM-A166P` (`Shardul's A16`) is not currently OS Bluetooth-paired with the Dell G15 5530. SurroundLink never bypasses Windows/Android OS Bluetooth pairing UI.
  - Live RFCOMM latency, throughput, and acoustic sync measurement vs Wi-Fi UDP/TCP remain pending until the owner completes interactive OS Bluetooth pairing between the laptop and smartphone.
