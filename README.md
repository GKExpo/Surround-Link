# SurroundLink by STC
Your devices. One immersive sound system.

Place an Android phone behind the listening position. Windows keeps the front sound on the laptop and sends the stereo difference signal to the phone. In the preferred setup, the laptop creates its own private wireless network. The December 2026 development build includes both applications. The Dell audio path has run locally. Windows-to-Galaxy pairing and acoustic alignment still require a hardware test.

## Build on Windows
Use Python 3.11, Git for Windows (includes OpenSSL), a 64-bit Windows machine with .NET Framework 4.8, JDK 17, Android SDK platform 35 and Build Tools 36.0.0. Run these commands from the repository root.

~~~powershell
.\windows\build.ps1
.\android\build.ps1
python -m unittest discover -s tests -v
.\tests\android-wire.ps1
~~~

The Android builder finds the standard SDK location or accepts the SDK directory with `-Sdk`. It creates a development signing key in the ignored build directory. Install the resulting APK on a USB-debugging-enabled, authorized test phone.

~~~powershell
adb install -r android/build/SurroundLink-debug.apk
~~~

## Play from the laptop
1. Run `.\windows\start.ps1` on the laptop. Keep the window open. It starts the private network, prints its temporary Wi-Fi credentials and lists local adapter addresses. Select the IPv4 address of the active Wi-Fi Direct adapter.
2. On the phone, open SurroundLink and enter the SSID, Wi-Fi password, laptop IPv4 address and pairing ticket. Tap **Join laptop private network** and accept Android's network prompt. Keep the receiver in the foreground.
3. Play stereo media on Windows. Centered speech can produce very little rear signal. Listen with material that pans left or right. The phone reports sequence progress, late drops, jitter and AudioTrack underruns.
4. Tap **Stop** on the phone to disconnect. Press Ctrl+C in the host window to stop sharing and release the private network. Restarting the host generates new credentials.

For a controlled front/rear test, launch with a stereo 16-bit PCM WAV. The host schedules the front and rear streams from the same source timeline.

~~~powershell
.\windows\start.ps1 -Wav .\example.wav -Front 0.65 -Rear 0.5 -Intensity 0.8 -Delay 100
~~~

Front gain and front scheduling apply to WAV mode. In system-loopback mode the media application owns the front output. Use the phone's signed rear-delay adjustment to calibrate arrival at the listening position.

## Fallbacks and troubleshooting
Use `-Mode PhoneHotspot` after enabling the phone hotspot and joining it from the laptop. Use `-Mode LAN` when both devices share a network. In either case choose **Use current network / phone hotspot** on the phone. The session always uses the selected laptop address on TCP 47832. Check the adapter address again after changing networks. If Windows prompts for firewall access, restrict access to the intended local network. A failed private-network start is reported separately.

See [environment and dependencies](docs/ENVIRONMENT.md), [protocol](docs/PROTOCOL.md), [hardware validation](docs/TESTING.md) and [feature status](PROJECT_STATUS.md). Start future development sessions with [AGENTS.md](AGENTS.md).
