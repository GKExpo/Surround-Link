# SurroundLink by STC
Your devices. One immersive sound system.

## Requirements recovered from the owner's development brief
STC — Shardul Technologies Corporation. Official repository GKExpo/Surround-Link, branch main. Initial target Dell G15 5530, i7-13650HX, RTX 3050 6 GB, 16 GB RAM, Windows 11 and Samsung Galaxy A16 5G SM-A166P with Android 16. Turn the phone behind the listener into a wireless rear speaker while content plays in front on the laptop.

0. Establish both applications, reproducible builds, diagnostics, a status matrix, technical documentation and persistent AI handover. Record actual SDKs, build tools, endpoints, adapters and device verification. Keep sensitive credentials out of version control.
1. Windows hosts a private network with modern Wi-Fi Direct legacy AP support. Android joins with user consent. Authenticate a local session. Diagnose actual connectivity. Support existing-network and phone-hotspot fallback. Test simultaneous private-network and internet access where supported. Router-free operation is mandatory.
2. Capture real Windows output with WASAPI. Stream sequenced PCM to Android AudioTrack with bounded buffers and start/stop controls. Verify audible phone output from laptop content.
3. Provide a controlled front/rear pipeline, stereo ambience extraction, mid/side processing, mono-safe rear signal, independent front and rear levels and adjustable intensity.
4. Synchronize monotonic clocks, timestamp presentations, schedule playback, adapt jitter buffering, correct drift, expose manual delay calibration and measure actual synchronization.
5. Known later requirements include security, testing and packaging. Deliver verified milestones, document limitations and retain instructions for the next agent. Preserve Windows security mechanisms. No experimental driver installation without approval.

## Specification provenance
The initiating detailed prompt was referenced but its body was unavailable during bootstrap. The requirements above reproduce the substance of the supplied correction. Later phase numbering, exact acceptance thresholds, stack prescriptions and additional deliverables from the earlier prompt await reconciliation. Implementation choices in other files are provisional where that source is missing.
