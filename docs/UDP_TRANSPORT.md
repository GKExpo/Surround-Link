# SurroundLink Secure Real-Time UDP Audio Transport (`v0.3.0`)

## 1. Purpose & Design Goals
Traditional TCP (`SL01`/`SL02`) guarantees ordered delivery, which causes **head-of-line blocking**: a single delayed Wi-Fi packet stalls subsequent frames and drives jitter buffer requirements upward (`80–220 ms`). SurroundLink's `v0.3.0` real-time UDP protocol (**`SLU1`**) eliminates TCP stall-amplification while maintaining strict TLS-backed authentication, AES-256-GCM confidentiality, replay resistance, and zero IP fragmentation.

---

## 2. Hybrid Architecture: Dual-Plane Control + Media
1. **TLS 1.2+ Control Channel (`TCP 47832`):**
   - Pinned X.509 RSA-2048 certificate authentication + `SL02` HMAC-protected capability exchange.
   - Exchanges random `8 B` `session_id`, `32 B` `udp_key`, client UDP port, `op_mode`, codec, and `frame_ms`.
   - Carries asynchronous `PROBE` / `PONG` clock-drift probes, `LATENCY_REPORT` HAL/ring telemetry (`hw_ms`, `ring_occ_ms`, `ring_target_ms` baseline, `underruns`, `jitter_ms`, `rtt_ms`, `lost`, `ooo`), `SYNC_STATE` front/rear compensation updates, and explicit `BYE` teardown.
2. **AES-256-GCM Media Plane (`UDP 47833`):**
   - Exact **26-byte AAD Header (`SLU1_HEADER`)**:
     - Magic: `"SLU1"` (`4 B`)
     - `session_id` (`8 B`)
     - Unsigned `seq` (`4 B` big-endian)
     - `target_us` presentation timestamp (`8 B`)
     - `codec_id` (`1 B`: `0 = PCM16`, `1 = Opus`)
     - `flags` (`1 B`)
   - **Nonce (`12 B`):** `session_id (8 B) || seq (4 B big-endian)`. Never repeated within a session.
   - **Payload Constraint (`MAX_UDP_PAYLOAD = 1100 B`):** With `26 B` header + `16 B` GCM authentication tag, every datagram (`<= 1142 B`) stays strictly below standard 1500 B MTU to avoid IP fragmentation (`480 B` PCM16 or `~61 B` Opus per 5 ms frame).

---

## 3. Windows Public Firewall Traversal & Android Replay Protection
- **Bidirectional Pinhole Punch (`UdpAudioTransport`):**
  - Android binds an ephemeral UDP port (`preUdp`) and advertises `udp_port` in `SL02` capabilities.
  - Windows `UdpAudioTransport` binds `UDP 47833` on the selected interface and immediately sends `SLUH_HOST + session_id` outbound to open the stateful Windows Defender Firewall rule even on **Public** Phone Hotspot profiles.
  - Android completes the handshake via `SLUH + session_id` -> `SLUA + session_id` acknowledgment (`punchUdp()`).
- **64-Packet Sliding Replay Window (`ReplayWindow.java`):**
  - Rejects duplicate (`ACCEPT` bitmask) and stale (`highestSeq - seq >= 64`) datagrams before AES-GCM decryption.
  - Accepts minor out-of-order Wi-Fi arrivals cleanly without dropping or stalling audio, accurately tracking `lostCount`, `outOfOrderCount`, and `replayDrops`.

---

## 4. Measured UDP vs TCP Hardware Comparison (Dell G15 <-> Galaxy `SM-A166P`, Hotspot)
- **UDP `PCM16 5 ms` + `Oboe/AAudio`:** `20.6 ms` HW HAL latency, `18–23 ms` ring target, `3.28–5.07 ms` RTT, **`0` overflows, `0` loss, `0` OOO, `0.0/min` underruns** during active streaming (and `1.2/min` across 60 s sustained + screen-off run).
- **UDP `Opus 5 ms (96 kbps)` + `Oboe/AAudio`:** `~61 B` media payload (vs `480 B` PCM16), `19.8–20.5 ms` HW latency, `0` loss, `0` OOO, verified PLC on `1..3` dropped frames.
- **TCP `PCM16 10 ms` + `Oboe/AAudio` (`SL02` fallback):** Preserved for restrictive networks; `0` overflows, `2.37 ms` RTT, subject to TCP congestion/HOL behavior on lossy links.
- **Legacy `v0.2.1` `TCP SL01/Compat` (`AudioTrack`):** `171 ms` OS buffer (`244.2 ms` HW latency, `290.2 ms` Est. total rear) retained in `Compatibility` mode.
