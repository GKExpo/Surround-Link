# Verification and hardware acceptance
Run from the project root with build dependencies in docs/ENVIRONMENT.md.

| Command | What it verifies |
|---|---|
| .\windows\build.ps1 | Compile WASAPI capture and WinRT provider |
| .\android\build.ps1 | Java compilation, dex, manifest packaging, zip alignment, debug signing and signature validation |
| python -m unittest discover -s tests -v | DSP, token/header validation, TLS and sequenced streaming with resync in memory; additional TCP test when loopback is permitted |
| .\tests\android-wire.ps1 | JVM fixtures for the actual Android frame parser and clock offset, including malformed lengths and wrap |
| python tests/probe_audio.py | Opt-in physical Windows output probe. Plays a quiet anti-phase 880 Hz cue, captures the render endpoint and analyzes the rear signal |

## Target-device acceptance record
Use Dell G15 and SM-A166P. Record OS build, receiver version, playback source, network mode and adapter state. Omit SSIDs, device identifiers and pairing credentials from public logs.

1. Start Windows private mode with no shared external router. Record publisher status/errors, adapter IPv4 presence, Android network approval, successful authentication and PCM sequence progress. Try denial, wrong ticket, phone Stop and two reconnections. Verify host teardown removes its advertisement.
2. Check usable internet on the laptop before and during an active private stream. Record active interfaces and observed success or failure. Repeat independently in LAN and phone-hotspot modes. Keep any failed private-mode run visible.
3. Test centered dialogue, isolated left/right, anti-phase and silence/resume at a comfortable level. Check that the phone physically emits the rear signal and the laptop retains front sound. Test WAV front/rear levels separately, loopback from a media player, file end, abrupt disconnect and app backgrounding.
4. Place an external recorder at the listening position and use paired front/rear test impulses with a known source offset. Identify each arrival separately, subtract source offset and repeat. Record median, range, high-percentile offset, listening distances, trim and jitter settings. Compare start and end offsets over a sustained run. Repeat under wireless load. Save aggregate measurements with user consent.
5. Inspect drop and underrun counts, interruption recovery and startup delay. Re-run with a different endpoint or rate. Gate release on reproducible results on real devices and reconciliation with the original specification.

## 2026-12-03 results
Windows helpers compiled. The local waveOut buffer drained and WASAPI produced 48000 Hz audio. The opt-in cue probe processed 20160 captured frames and detected the 880 Hz component after side extraction. Android APK passed v3 signature verification. Java wire fixtures passed. Six Python tests passed, including 1001 encrypted frames and periodic sync. The seventh test skipped because the sandbox rejected a TCP loopback connection. A repeat Windows probe captured 19200 frames and detected the cue again. The host reached local TCP listen. APK metadata confirmed min API 29, target API 35 and launchable MainActivity. No Galaxy audio, internet-continuity, physical synchronization or end-to-end latency measurement was obtained.

Latest rerun: all seven Python tests passed, including the actual TCP loopback session. The APK installed on the Galaxy SM-A166P and MainActivity cold-launched successfully.
