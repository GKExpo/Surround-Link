# SurroundLink by STC — Release & Packaging Guide (`v0.3.0`)

## 1. Prerequisites
- **Windows Toolchain:**
  - `.NET Framework 4.x` (`csc.exe` at `%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe`)
  - Python 3.11+ on PATH + embeddable archive cached/downloaded by `windows/package.ps1`
  - Git for Windows (`mingw64\bin\openssl.exe`, `libssl-3-x64.dll`, `libcrypto-3-x64.dll`)
  - Standalone UCRT `libopus-0.dll` (`C:\msys64\ucrt64\bin\libopus-0.dll`, bundled into `engine\opus\libopus-0.dll`)
  - Inno Setup 6 (`ISCC.exe`)
- **Android Toolchain:**
  - Android SDK (`platform 35`, `build-tools 35.0.0+`, `adb.exe`, `apksigner.bat`)
  - Android NDK `27.0.12077973` & CMake `3.22.1` (auto-managed by Gradle `8.13` / AGP `8.9.1`)
  - `third_party/opus` (Xiph `libopus 1.5.2`, auto-fetched by `android/build.ps1`, excluded via `.gitignore`)

---

## 2. Clean Build & Verification Steps
1. Run all automated tests:
   ```powershell
   .\tests\android-wire.ps1
   python -m unittest discover -s tests -v
   ```
2. Build Android APK, verify signature, and deploy to authorized test phone:
   ```powershell
   .\android\build.ps1
   $apksigner = Get-ChildItem "$env:USERPROFILE\AppData\Local\Android\Sdk\build-tools\*\apksigner.bat" | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
   & $apksigner verify --verbose android\build\SurroundLink-Android-debug.apk
   & "$env:USERPROFILE\AppData\Local\Android\Sdk\platform-tools\adb.exe" install -r android\build\SurroundLink-Android-debug.apk
   ```
3. Build Windows native helpers, WPF executable, portable ZIP, and Inno Setup installer:
   ```powershell
   .\windows\package.ps1
   ```
4. Generate `windows\build\distribution\SHA256SUMS.txt` over `SurroundLink-Setup-x64.exe`, `SurroundLink-Windows-x64.zip`, and `SurroundLink-Android-debug.apk`.

---

## 3. Git & GitHub Release Publication Rules
- Inspect `git fetch origin` and `git log -n 5 --oneline origin/main` before pushing; never force-push.
- Never stage private keys, pairing secrets, `trusted.dat`, `third_party/opus/`, or personal Wi-Fi SSIDs.
- Always create a **real GitHub Release object** via GitHub REST API or UI (never a bare tag alone), preserve prior releases (`v0.2.0`, `v0.2.1`), classify experimental/pending-listening builds honestly (`prerelease=true`), upload all 4 assets (`SurroundLink-Setup-x64.exe`, `SurroundLink-Windows-x64.zip`, `SurroundLink-Android-debug.apk`, `SHA256SUMS.txt`), and independently download + checksum-verify every published asset after upload.
