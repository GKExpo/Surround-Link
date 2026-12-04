param([string]$Sdk=$env:ANDROID_HOME, [string]$Gradle)
$ErrorActionPreference='Stop'
$repoRoot = Split-Path $PSScriptRoot -Parent
$opusDir = Join-Path $repoRoot 'third_party\opus'
if (!(Test-Path (Join-Path $opusDir 'CMakeLists.txt'))) {
    $tgz = Join-Path $PSScriptRoot 'build\opus-1.5.2.tar.gz'
    New-Item -ItemType Directory -Force (Split-Path $tgz), $opusDir | Out-Null
    Invoke-WebRequest -Uri 'https://github.com/xiph/opus/releases/download/v1.5.2/opus-1.5.2.tar.gz' -OutFile $tgz
    & python -c "import tarfile; tf=tarfile.open(r'$tgz','r:gz'); [setattr(m,'name',m.name.split('/',1)[1]) or tf.extract(m, r'$opusDir') for m in tf.getmembers() if '/' in m.name and m.name.split('/',1)[1]]"
    Remove-Item $tgz -ErrorAction SilentlyContinue
}
if (!$Sdk) { $Sdk=Join-Path $env:USERPROFILE 'AppData\Local\Android\Sdk' }
$env:ANDROID_HOME=$Sdk
if (!$Gradle) { $Gradle=(Get-Command gradle -ErrorAction SilentlyContinue).Source }
if (!$Gradle) { $Gradle=(Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.13-bin" -Recurse -Filter gradle.bat | Select-Object -First 1).FullName }
if (!$Gradle) { throw 'Gradle 8.13 is required for a development build.' }
& $Gradle -p $PSScriptRoot :app:assembleDebug --console plain
if ($LASTEXITCODE) {throw 'Android build failed'}
$out="$PSScriptRoot\build\SurroundLink-Android-debug.apk"
Copy-Item "$PSScriptRoot\app\build\outputs\apk\debug\app-debug.apk" $out -Force
& "$Sdk\build-tools\36.0.0\apksigner.bat" verify $out
if ($LASTEXITCODE) {throw 'Signature verification failed'}
Write-Output $out
