$ErrorActionPreference='Stop'
& "$PSScriptRoot\build.ps1"
if($LASTEXITCODE){throw 'Native helper build failed'}
$out="$PSScriptRoot\build"
$app="$out\product"
$dist="$out\distribution"
New-Item -ItemType Directory -Force $dist,"$app\engine\build","$app\engine\transports","$app\engine\opus","$app\runtime","$app\engine\tls","$app\notices" | Out-Null
& python "$PSScriptRoot\desktop\mark.py"
if($LASTEXITCODE){throw 'Icon build failed'}
$f="$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319"
$wpf="$f\WPF"
& "$f\csc.exe" /nologo /target:winexe /platform:x64 /optimize+ "/win32icon:$out\SurroundLink.ico" "/out:$app\SurroundLink.exe" "/resource:$PSScriptRoot\desktop\Shell.xaml,Shell.xaml" "/r:$wpf\PresentationFramework.dll" "/r:$wpf\PresentationCore.dll" "/r:$wpf\WindowsBase.dll" /r:System.Xaml.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Security.dll "$PSScriptRoot\desktop\*.cs"
if($LASTEXITCODE){throw 'Desktop build failed'}
Copy-Item "$out\Capture.exe","$out\FrontRenderer.exe","$out\BluetoothHelper.exe","$out\PrivateNetwork.exe" "$app\engine\build" -Force
Copy-Item "$PSScriptRoot\host.py","$PSScriptRoot\front.py","$PSScriptRoot\front_renderer.py","$PSScriptRoot\calibration.py","$PSScriptRoot\crypto_gcm.py","$PSScriptRoot\opus_codec.py" "$app\engine" -Force
Copy-Item "$PSScriptRoot\transports\*.py" "$app\engine\transports" -Force

$opusDll = $null
foreach($cand in @("C:\msys64\ucrt64\bin\libopus-0.dll", "C:\msys64\clang64\bin\libopus-0.dll", "$PSScriptRoot\..\third_party\opus\libopus-0.dll")) {
    if(Test-Path $cand) { $opusDll = $cand; break }
}
if(-not $opusDll) { throw 'Required libopus-0.dll runtime not found' }
Copy-Item $opusDll "$app\engine\opus\libopus-0.dll" -Force

$opusLicense = "$PSScriptRoot\..\third_party\opus\COPYING"
if(Test-Path $opusLicense) { Copy-Item $opusLicense "$app\notices\Opus.txt" -Force }

$gitRoot=Split-Path (Split-Path (Get-Command git).Source)
$ssl="$gitRoot\mingw64"
Copy-Item "$ssl\bin\openssl.exe","$ssl\bin\libssl-3-x64.dll","$ssl\bin\libcrypto-3-x64.dll" "$app\engine\tls" -Force
"[req]","distinguished_name=dn","[dn]" | Set-Content -Encoding ascii "$app\engine\tls\openssl.cnf"
Copy-Item "$ssl\share\licenses\openssl\LICENSE" "$app\notices\OpenSSL.txt" -Force
$zip="$out\python-3.11.9-embed-amd64.zip"
if(!(Test-Path $zip)){Invoke-WebRequest -Uri 'https://www.python.org/ftp/python/3.11.9/python-3.11.9-embed-amd64.zip' -OutFile $zip}
Expand-Archive -LiteralPath $zip -DestinationPath "$app\runtime" -Force
$pthFile = "$app\runtime\python311._pth"
if(-not ((Get-Content $pthFile) -contains '..\engine')) { Add-Content $pthFile '..\engine' }
Copy-Item "$PSScriptRoot\..\docs\THIRD_PARTY_NOTICES.md" "$app\notices" -Force
& python -c "import os, zipfile; root=r'$app'; z=zipfile.ZipFile(r'$dist\SurroundLink-Windows-x64.zip','w',zipfile.ZIP_DEFLATED); [z.write(os.path.join(dp,f), os.path.relpath(os.path.join(dp,f), root)) for dp,_,fs in os.walk(root) for f in fs]; z.close()"
if($LASTEXITCODE){throw 'ZIP build failed'}
$iscc=(Get-Command iscc -ErrorAction SilentlyContinue).Source
if(!$iscc){$iscc="$env:USERPROFILE\AppData\Local\Programs\Inno Setup 6\ISCC.exe"}
& $iscc /Q "$PSScriptRoot\desktop\setup.iss"
if($LASTEXITCODE){throw 'Installer build failed'}
