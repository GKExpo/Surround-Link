# Feature status
2026-12-03. BUILT means source compiled or ran. TESTED names the exercised path. HARDWARE means evidence from a device. An open acceptance gate keeps its own row.

| Capability | State | Evidence or remaining gate |
|---|---|---|
| Local repository and origin | CONFIGURED | main is unborn, official URL set |
| Milestone commits and publication | BLOCKED | .git/index.lock denied, remote readable and empty, integration write 403 |
| Specification and engineering handover | PARTIAL | Correction captured, full original master text unavailable |
| Windows host and Android receiver builds | TESTED | Both helpers compiled, APK v3 signature verified |
| Windows adapter discovery | HARDWARE | Intel AX201 and Wi-Fi Direct virtual adapters enumerated |
| Private Wi-Fi GO and joining | BUILT / BLOCKED | Publisher reached start attempt, no Started event or credentials observed within bounded probe |
| Android local-network request and network-bound socket | BUILT | Android approval, denial, network loss and reconnect require device |
| Phone hotspot and LAN | BUILT | Same session code with manual interface selection, no device connection verified |
| Concurrent internet and private audio | NOT_VERIFIED | Test on target adapter and phone |
| Session authentication, sequencing and encrypted PCM | TESTED on loopback | TLS pin, token, payload and periodic resync exercised. Host reached TCP listen on loopback. Latest rerun passed the TCP client connection and encrypted PCM session |
| Device diagnostics | PARTIAL | Local IPv4 list, provider state, RTT, frames, interarrival jitter, late drops and underruns implemented |
| Loopback capture and source formats | HARDWARE / PARTIAL | 48 kHz on Dell. Supports PCM16 and float32 endpoint mix, first two channels only |
| Android AudioTrack and stop/start | BUILT | APK installed and launched successfully on SM-A166P. Phone playback and route changes unverified |
| Stereo ambience and mono rear | TESTED | Side difference, gain and center cancellation unit tests |
| Controlled front/rear rendering | PARTIAL | PCM16 stereo WAV front waveOut exercised on Dell, remote speaker unverified |
| Independent levels and intensity | IMPLEMENTED | Startup controls, WAV front gain, rear gain and intensity. Live system front remains owned by source application |
| Bounded buffering | IMPLEMENTED | Six capture chunks, bounded front queue and AudioTrack buffer, late-frame rejection. Load testing pending |
| Clock exchange, timestamps and periodic drift adjustment | PARTIAL | TLS probes tested and Java offset fixture passed. Playback-rate effect unmeasured |
| Adaptive jitter allowance, scheduling and manual trim | BUILT | Receiver code, no acoustic or long-run validation |
| Full-system controlled front delay | PLANNED | Requires an independently routed source before rendering to speakers. Loopback alone does not grant this control |
| Synchronization performance | NOT_VERIFIED | No phone or acoustic timing measurements |
| Packaging | PARTIAL | Windows source launcher and local signed Android debug APK. Release distribution pending |
| Security and regression testing | PARTIAL | Pin and pairing design, partial tests. Device negative cases and stress suite pending |
