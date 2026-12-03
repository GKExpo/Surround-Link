[CmdletBinding()]
param(
    [ValidateSet('Private','LAN','PhoneHotspot')] [string]$Mode = 'Private',
    [string]$Bind,
    [string]$Wav,
    [ValidateRange(0,1)][double]$Front = 1,
    [ValidateRange(0,1)][double]$Rear = 1,
    [ValidateRange(0,1)][double]$Intensity = 1,
    [ValidateRange(0,500)][int]$Delay = 100
)
$ErrorActionPreference = 'Stop'
$provider = $null
try {
    if (!(Test-Path "$PSScriptRoot\build\Capture.exe") -or !(Test-Path "$PSScriptRoot\build\PrivateNetwork.exe")) {
        & "$PSScriptRoot\build.ps1"
    }
    if ($Mode -eq 'Private') {
        $info = New-Object Diagnostics.ProcessStartInfo
        $info.FileName = Join-Path $PSScriptRoot 'build\PrivateNetwork.exe'
        $info.UseShellExecute = $false
        $info.RedirectStandardInput = $true
        $info.RedirectStandardOutput = $true
        $provider = [Diagnostics.Process]::Start($info)
        $ready = $provider.StandardOutput.ReadLineAsync()
        if (!$ready.Wait(20000) -or !$ready.Result) { throw 'Windows did not start the private network. Check the Wi-Fi adapter and Mobile hotspot state.' }
        Write-Host $ready.Result
        Write-Host ($provider.StandardOutput.ReadLine())
        Write-Host 'Choose the address on the active Wi-Fi Direct virtual adapter.'
    } elseif ($Mode -eq 'PhoneHotspot') {
        Write-Host 'Enable the phone hotspot and join it from Windows. Choose the laptop Wi-Fi address below.'
    } else {
        Write-Host 'Join the same local network on both devices. Choose the laptop address below.'
    }
    & "$PSScriptRoot\diagnostics.ps1" | Format-Table -AutoSize | Out-Host
    if (!$Bind) { $Bind = Read-Host 'Laptop IPv4 for the receiver' }
    $culture = [Globalization.CultureInfo]::InvariantCulture
    $options = @('--bind',$Bind,'--front',$Front.ToString($culture),'--rear',$Rear.ToString($culture),'--intensity',$Intensity.ToString($culture),'--delay',$Delay)
    if ($Wav) { $options += @('--wav',$Wav) }
    & python -u "$PSScriptRoot\host.py" @options
    if ($LASTEXITCODE) { throw "Host exited with code $LASTEXITCODE" }
} finally {
    if ($provider) {
        if (!$provider.HasExited) {
            try { $provider.StandardInput.WriteLine() } catch [IO.IOException] {}
            if (!$provider.WaitForExit(3000)) { $provider.Kill() }
        }
        $provider.Dispose()
    }
}
