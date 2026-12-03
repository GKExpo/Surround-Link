param([string]$Sdk = $env:ANDROID_HOME)
$ErrorActionPreference = 'Stop'
if (!$Sdk) { $Sdk = Join-Path ([Environment]::GetFolderPath('UserProfile')) 'AppData\Local\Android\Sdk' }
$bt = Join-Path $Sdk 'build-tools\36.0.0'
$api = Join-Path $Sdk 'platforms\android-35\android.jar'
if (!(Test-Path $api) -or !(Test-Path "$bt\aapt2.exe")) { throw "Install Android platform 35 and Build Tools 36.0.0, or pass -Sdk path." }
function Run([string]$exe, [array]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed ($LASTEXITCODE)" }
}
$out = Join-Path $PSScriptRoot 'build'
$stage = Join-Path $out ([Guid]::NewGuid().ToString('N'))
$classes = Join-Path $stage 'classes'
$dex = Join-Path $stage 'dex'
New-Item -Force -ItemType Directory $classes,$dex | Out-Null
try {
    $src = Join-Path $PSScriptRoot 'app\src\main'
    $sources = @(Get-ChildItem "$src\java" -Recurse -Filter '*.java' | ForEach-Object FullName)
    Run javac (@('--release','8','-classpath',$api,'-encoding','UTF-8','-d',$classes) + $sources)
    Run jar @("-J-Djava.io.tmpdir=$stage",'cf',"$stage\classes.jar",'-C',$classes,'.')
    Run "$bt\d8.bat" @('--min-api','29','--lib',$api,'--output',$dex,"$stage\classes.jar")
    Run "$bt\aapt2.exe" @('link','-I',$api,'--manifest',"$src\AndroidManifest.xml",'-o',"$stage\base.apk")
    Run jar @("-J-Djava.io.tmpdir=$stage",'uf',"$stage\base.apk",'-C',$dex,'classes.dex')
    Run "$bt\zipalign.exe" @('-f','4',"$stage\base.apk","$stage\aligned.apk")
    $debugKey = Join-Path $out 'debug.keystore'
    if (!(Test-Path $debugKey)) {
        Run keytool @('-genkeypair','-keystore',$debugKey,'-storepass','android','-keypass','android','-alias','androiddebugkey','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=SurroundLink Debug')
    }
    $apk = Join-Path $out 'SurroundLink-debug.apk'
    Run "$bt\apksigner.bat" @('sign','--ks',$debugKey,'--ks-pass','pass:android','--out',"$stage\signed.apk","$stage\aligned.apk")
    Run "$bt\apksigner.bat" @('verify','--verbose',"$stage\signed.apk")
    Copy-Item "$stage\signed.apk" $apk -Force
    Write-Output $apk
} finally {
    $resolved = (Resolve-Path $stage).Path
    if ([IO.Path]::GetDirectoryName($resolved) -eq (Resolve-Path $out).Path) { Remove-Item -LiteralPath $resolved -Recurse -Force }
}
