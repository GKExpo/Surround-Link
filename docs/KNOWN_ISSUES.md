# SurroundLink Known Issues & Limitations

1. **Unsigned Windows Binaries (`SurroundLink-Setup-x64.exe`, `SurroundLink.exe`):** Currently unsigned; Windows Defender SmartScreen displays a warning on first run until signed with an STC Authenticode certificate.
2. **Debug-Signed Android APK:** `SurroundLink-Android-debug.apk` uses a local development debug keystore rather than an owner-managed release keystore.
3. **Automatic Windows Wi-Fi Direct (`PrivateNetwork.exe`):** Timed out after 12 s on the Dell G15 5530 while `Local Area Connection* 4` (`Microsoft Wi-Fi Direct Virtual Adapter #4`) was already `Up` at `72.2 Mbps`. Use **Android Phone Hotspot** for verified router-free playback.
4. **System-Wide WASAPI Front Delay:** Ordinary WASAPI loopback cannot delay laptop front speakers independently of Windows playback. Controlled `--wav` mode supports full `-500..+500 ms` relative delay; system-wide interception requires a future signed virtual audio endpoint.
5. **Human-Ear Audible & Acoustic Mic Verification Pending:** Automated hardware tests verified packet delivery, `AudioTrack` continuity (`0` underruns across 9,000+ frames), and buffer stability across `-200..+500 ms`, but owner listening confirmation and external-mic acoustic arrival measurements remain pending.
6. **Public Wi-Fi Profile Inbound Firewall:** On Windows networks classified as **Public**, Windows Defender Firewall may block inbound `TCP 47832` connections from the phone until allowed or until the network profile is set to **Private**.
