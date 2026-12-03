$interfaces = [Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces()
foreach ($nic in $interfaces) {
    $ips = $nic.GetIPProperties().UnicastAddresses | Where-Object { $_.Address.AddressFamily -eq 'InterNetwork' }
    foreach ($addr in $ips) {
        [pscustomobject]@{ Adapter=$nic.Name; Description=$nic.Description; Status=$nic.OperationalStatus; HostIPv4=$addr.Address.IPAddressToString }
    }
}
Write-Host 'Use an IPv4 address reachable by the phone. Re-run after starting the private network.'
