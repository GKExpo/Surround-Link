$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $root 'android\build\wire-tests'
New-Item -Force -ItemType Directory $out | Out-Null
$javaDir = Join-Path $root 'android\app\src\main\java\online\shardul\surroundlink'
& javac --release 8 -d $out `
    "$javaDir\Wire.java" `
    "$javaDir\OperatingMode.java" `
    "$javaDir\StabilityProfile.java" `
    "$javaDir\PcmRingBuffer.java" `
    "$javaDir\DelayController.java" `
    "$javaDir\transport\ReplayWindow.java" `
    "$PSScriptRoot\WireTest.java" `
    "$PSScriptRoot\AudioEngineTest.java"
if ($LASTEXITCODE) { throw 'Android JVM test compilation failed' }
& java -cp $out online.shardul.surroundlink.WireTest
if ($LASTEXITCODE) { throw 'Wire test failed' }
& java -cp $out online.shardul.surroundlink.AudioEngineTest
if ($LASTEXITCODE) { throw 'AudioEngine test failed' }
