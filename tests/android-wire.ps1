$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $root 'android\build\wire-tests'
New-Item -Force -ItemType Directory $out | Out-Null
& javac --release 8 -d $out "$root\android\app\src\main\java\online\shardul\surroundlink\Wire.java" "$PSScriptRoot\WireTest.java"
if ($LASTEXITCODE) { throw 'Wire test compilation failed' }
& java -cp $out online.shardul.surroundlink.WireTest
if ($LASTEXITCODE) { throw 'Wire test failed' }
