# Windows development inventory — 2026-12-03
The managed shell and an interactive desktop can expose different device and network capabilities.

| Item | Observation |
|---|---|
| Laptop / OS | BIOS reports Dell G15 5530; Windows 11 26H2 build 26300 |
| Processor / GPU / RAM | Registry reports i7-13650HX, Intel UHD and RTX 3050 6GB Laptop GPU. GlobalMemoryStatusEx reports 15.69 GiB available physical capacity to Windows |
| Git / Python | Git 2.55.0.windows.5; Python 3.11.9 |
| .NET | No SDK reported by dotnet --list-sdks. Core and desktop runtime versions include 6.0.31, 8.0.29 and 10.0.11. In-box Framework compiler product version 14.8.10001.0 built the C# helpers |
| Visual Studio, Windows SDK, WDK | cl and MSBuild unavailable on PATH. No VS 2022 installation found in standard roots. Windows Kits 8.1 Include/Lib present; Windows Kits 10 Include and WDK absent from inspected paths. Current build uses System32 WinMetadata. No driver dependency |
| Android Studio / Java | Studio executable product version 262.10968.63.0-AI; Microsoft OpenJDK 17.0.21 |
| Android SDK | User's normal Android SDK has platforms android-35 and android-37.0, Build Tools 34.0.0/36.0.0 and Platform Tools 37.0.1. C:\Android\Sdk contains Platform Tools only. The sandbox LOCALAPPDATA resolves differently from the desktop path |
| Gradle | Gradle 8.13 distribution and Android Gradle Plugin 8.7.3/8.9.1 cached. No system gradle command. Current script invokes the SDK tools directly |
| ADB / phone | adb 1.0.41, build 37.0.1-15733141. Both platform-tools copies failed to start/connect to the local ADB server. Device list, Android version and SM-A166P are unverified. An API 37 AVD is configured |
| Audio | Three active render entries in registry enumeration including Realtek-related and Steam streaming endpoints. WASAPI selected the default multimedia endpoint at 48000 Hz. No raw endpoint ID retained |
| Network | Intel Wi-Fi 6 AX201 160MHz up. Two Microsoft Wi-Fi Direct virtual adapters observed, one up and one down. VirtualBox host-only up, Realtek Ethernet and Bluetooth PAN down. Adapter presence alone cannot establish group-owner or concurrent-radio support |
| Restrictions | CIM enumeration denied, netsh wlan context unavailable. Native interface API and registry provided the inventory. Direct Git DNS failed, GitHub API could read repository metadata, integration write returned 403. Outbound local TCP test failed with WinError 10013 |

## Setting up another workstation
Install Git for Windows with its native mingw64 OpenSSL, Python 3.11, JDK 17 and Android Studio. In SDK Manager select Android SDK Platform 35, Build-Tools 36.0.0 and Platform-Tools. Point ANDROID_HOME or android/build.ps1 -Sdk at that installation. Make java, javac, jar and keytool visible in the shell. Use a current Windows 11 installation with .NET Framework 4.8, 64-bit framework compiler and Windows Runtime metadata. Additional .NET SDK, Windows Driver Kit and kernel driver installation are unnecessary for these two helpers. If later native projects need them, obtain Visual Studio Build Tools and the matching SDK/WDK through Microsoft's installers as a separate decision. Enable Android USB debugging and accept the phone's device authorization for hardware validation.
