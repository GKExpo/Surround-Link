# SurroundLink context
STC builds a Windows host and Android foreground rear speaker. Router-free Windows private Wi-Fi is mandatory. The other two transport setups are phone hotspot and existing LAN. Preserve local front sound, authenticated sessions, mono-compatible stereo ambience, user-adjustable levels and calibrated timing.

The first implementation uses Windows .NET Framework C# helpers for WinRT legacy GO and WASAPI loopback. Python 3.11 handles host control, TLS, PCM processing and WAV front output via waveOut. PowerShell starts the appropriate provider and builds both apps. Native Android Java handles WifiNetworkSpecifier, per-network sockets, pinned TLS and AudioTrack. Protocol SL01 carries framed mono PCM and monotonic presentation times on one local TCP connection.

Verified on the Dell: Windows builds, WASAPI at 48 kHz and local front playback with a detectable rear test tone. Android APK compiled, signed and verified. JVM parsing tests and in-memory TLS/audio tests passed. All seven host tests now pass, including encrypted TCP loopback. APK installation and cold launch on the Galaxy SM-A166P succeeded. Private Wi-Fi, phone playback, internet continuity and acoustic sync still require verification. No Git commits or push succeeded.

Read AI_HANDOVER.md for the exact resumption point, docs/MASTER_SPECIFICATION.md for product scope and its source gap, docs/PROTOCOL.md for wire details, and docs/TESTING.md for acceptance.
