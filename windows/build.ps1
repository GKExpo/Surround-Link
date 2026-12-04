$ErrorActionPreference = 'Stop'
$framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
$meta = Join-Path $env:WINDIR 'System32\WinMetadata'
$out = Join-Path $PSScriptRoot 'build'
New-Item -ItemType Directory -Force $out | Out-Null
& "$framework\csc.exe" /nologo /optimize+ "/out:$out\Capture.exe" "$PSScriptRoot\Capture.cs"
if ($LASTEXITCODE) { throw 'Capture build failed' }
& "$framework\csc.exe" /nologo /optimize+ "/out:$out\FrontRenderer.exe" "$PSScriptRoot\FrontRenderer.cs"
if ($LASTEXITCODE) { throw 'FrontRenderer build failed' }
& "$framework\csc.exe" /nologo /optimize+ "/out:$out\PrivateNetwork.exe" "/r:$framework\System.Runtime.dll" "/r:$framework\System.Runtime.InteropServices.WindowsRuntime.dll" "/r:$framework\System.Runtime.WindowsRuntime.dll" "/r:$meta\Windows.Foundation.winmd" "/r:$meta\Windows.Devices.winmd" "/r:$meta\Windows.Security.winmd" "$PSScriptRoot\PrivateNetwork.cs"
if ($LASTEXITCODE) { throw 'Wireless provider build failed' }
& "$framework\csc.exe" /nologo /optimize+ "/out:$out\BluetoothHelper.exe" "/r:$framework\System.Runtime.dll" "/r:$framework\System.Runtime.InteropServices.WindowsRuntime.dll" "/r:$framework\System.Runtime.WindowsRuntime.dll" "/r:$meta\Windows.Foundation.winmd" "/r:$meta\Windows.Devices.winmd" "$PSScriptRoot\BluetoothHelper.cs"
if ($LASTEXITCODE) { throw 'BluetoothHelper build failed' }
