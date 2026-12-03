# Development roadmap
These gates follow the supplied Phase 0–4 brief. Later workstreams reflect the known security, verification and packaging scope. Reconcile their numbering and thresholds when the original full prompt is available.

| Phase | Delivered | Acceptance gate / remaining work |
|---|---|---|
| 0 Initialization | Both source trees, offline build scripts, environment inventory, official remote, documented architecture | Confirm full original spec; create local and remote milestones from writable Git session |
| 1 Wireless | WinRT GO publisher and listener, Android consent-based join, interface-bound sockets, fallback selection and TLS | Get Started, join the Galaxy without a router, verify authenticated traffic, stop/rejoin, confirm optional simultaneous internet. Test fallback modes separately |
| 2 Real audio | WASAPI output capture, sequenced PCM frames, bounded queues, Android streaming AudioTrack, stop controls | Debug APK installed and launched on SM-A166P. Verify audible laptop media in each network mode. Exercise idle periods, device loss and restart |
| 3 Distributed audio | Mid/side rear projection, mono output, gains, controlled stereo WAV front playback | Compare mono, panned and anti-phase clips at listening position. Verify independent levels on devices. Determine requirements for system-wide controlled routing |
| 4 Synchronization | Clock probes, periodic resync, timestamps, jitter allowance, scheduled writes, playback-rate adjustment and manual calibration | Measure front/rear impulses and drift over time, measure CPU and underruns, refine using device presentation timestamps |
| Security and resilience | Local credentials, explicit interface, certificate pin, temporary identities and receiver lifecycle | Test wrong pin, stale ticket, malformed frames, repeated disconnects and sustained load on device |
| Packaging and release | Reproducible local debug build path | Validate on clean Windows installation, define release signing outside source, produce versioned installable artifacts after hardware acceptance |

Next implementation session starts with the private wireless gate. Keep LAN testing available as a second path to localize radio and audio failures. Record actual measurements before adopting latency or drop targets.
