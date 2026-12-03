# SurroundLink Release Guide

## Release Workflow
1. **Verify Code & Tests:**
   ```powershell
   python -m unittest discover -s tests -v
   .\tests\android-wire.ps1
   ```
2. **Bump Version Metadata Consistently:**
   - Windows WPF: `windows/desktop/Desktop.cs` (`AssemblyVersion`), `windows/desktop/Shell.xaml` (rail + About text), `windows/desktop/setup.iss` (`AppVersion`).
   - Android: `android/app/build.gradle` (`versionCode`, `versionName`), `android/app/src/main/java/online/shardul/surroundlink/MainActivity.kt` (About text).
3. **Build Clean Distribution Artifacts:**
   ```powershell
   .\windows\package.ps1
   .\android\build.ps1
   ```
4. **Hardware Verification:** Install the built APK on Galaxy `SM-A166P`, run delay sweep and sustained streaming benchmarks, and capture updated UI screenshots if changed.
5. **Generate Checksums:** Compute lowercase SHA-256 hashes for `SurroundLink-Setup-x64.exe`, `SurroundLink-Windows-x64.zip`, and `SurroundLink-Android-debug.apk` into `SHA256SUMS.txt` (do not reuse checksums from earlier versions).
6. **Commit, Tag & Publish Release:**
   - Commit and push all source/doc changes to `origin/main` first.
   - Create an annotated tag (`git tag -a vX.Y.Z -m "..."`) and push it (`git push origin vX.Y.Z`).
   - Create an actual **GitHub Release** (not just a tag) via `gh release create` or GitHub REST API using `docs/releases/vX.Y.Z.md`, and upload all 4 assets (`SurroundLink-Setup-x64.exe`, `SurroundLink-Windows-x64.zip`, `SurroundLink-Android-debug.apk`, `SHA256SUMS.txt`).
7. **Post-Release Verification:** Independently download all uploaded assets into a temporary directory outside the repository, verify SHA-256 hashes against `SHA256SUMS.txt`, inspect the portable ZIP contents, and verify `apksigner verify` on the downloaded APK.
