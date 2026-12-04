using System;
using System.Collections.Generic;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.Rfcomm;
using Windows.Devices.Enumeration;
using Windows.Foundation;

class BluetoothHelper
{
    static readonly Guid ServiceUuid = new Guid("7f2d6e40-8a1c-4b9e-9c3d-5f1a2b3c4d5e");

    [StructLayout(LayoutKind.Sequential)]
    struct SYSTEMTIME {
        public ushort wYear, wMonth, wDayOfWeek, wDay, wHour, wMinute, wSecond, wMilliseconds;
    }

    [StructLayout(LayoutKind.Sequential)]
    struct BLUETOOTH_DEVICE_SEARCH_PARAMS {
        public uint dwSize;
        [MarshalAs(UnmanagedType.Bool)] public bool fReturnAuthenticated;
        [MarshalAs(UnmanagedType.Bool)] public bool fReturnRemembered;
        [MarshalAs(UnmanagedType.Bool)] public bool fReturnUnknown;
        [MarshalAs(UnmanagedType.Bool)] public bool fReturnConnected;
        [MarshalAs(UnmanagedType.Bool)] public bool fIssueInquiry;
        public byte cTimeoutMultiplier;
        public IntPtr hRadio;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    struct BLUETOOTH_DEVICE_INFO {
        public uint dwSize;
        public ulong Address;
        public uint ulClassofDevice;
        [MarshalAs(UnmanagedType.Bool)] public bool fConnected;
        [MarshalAs(UnmanagedType.Bool)] public bool fRemembered;
        [MarshalAs(UnmanagedType.Bool)] public bool fAuthenticated;
        public SYSTEMTIME stLastSeen;
        public SYSTEMTIME stLastUsed;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 248)]
        public string szName;
    }

    [DllImport("BluetoothAPIs.dll", SetLastError = true)]
    static extern IntPtr BluetoothFindFirstDevice(ref BLUETOOTH_DEVICE_SEARCH_PARAMS pbtsp, ref BLUETOOTH_DEVICE_INFO pbtdi);

    [DllImport("BluetoothAPIs.dll", SetLastError = true)]
    static extern bool BluetoothFindNextDevice(IntPtr hFind, ref BLUETOOTH_DEVICE_INFO pbtdi);

    [DllImport("BluetoothAPIs.dll", SetLastError = true)]
    static extern bool BluetoothFindDeviceClose(IntPtr hFind);

    [DllImport("Ws2_32.dll", SetLastError = true)]
    static extern int WSAStartup(ushort wVersionRequested, byte[] wsaData);

    [DllImport("Ws2_32.dll", SetLastError = true)]
    static extern int WSACleanup();

    [DllImport("Ws2_32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    static extern int WSALookupServiceBegin(ref WSAQUERYSET lpqsRestrictions, uint dwControlFlags, out IntPtr lphLookup);

    [DllImport("Ws2_32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    static extern int WSALookupServiceNext(IntPtr hLookup, uint dwControlFlags, ref int lpdwBufferLength, IntPtr pqsResults);

    [DllImport("Ws2_32.dll", SetLastError = true)]
    static extern int WSALookupServiceEnd(IntPtr hLookup);

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    struct WSAQUERYSET {
        public uint dwSize;
        public string lpszServiceInstanceName;
        public IntPtr lpServiceClassId;
        public IntPtr lpVersion;
        public string lpszComment;
        public uint dwNameSpace;
        public IntPtr lpNSProviderId;
        public string lpszContext;
        public uint dwNumberOfProtocols;
        public IntPtr lpafpProtocols;
        public string lpszQueryString;
        public uint dwNumberOfCsAddrs;
        public IntPtr lpcsaBuffer;
        public uint dwOutputFlags;
        public IntPtr lpBlob;
    }

    static string FormatMac(ulong addr)
    {
        return string.Format(
            CultureInfo.InvariantCulture,
            "{0:X2}:{1:X2}:{2:X2}:{3:X2}:{4:X2}:{5:X2}",
            (addr >> 40) & 0xFF, (addr >> 32) & 0xFF, (addr >> 24) & 0xFF,
            (addr >> 16) & 0xFF, (addr >> 8) & 0xFF, addr & 0xFF);
    }

    static ulong ParseMac(string mac)
    {
        string clean = (mac ?? "").Replace(":", "").Replace("-", "").Trim();
        return ulong.Parse(clean, NumberStyles.HexNumber, CultureInfo.InvariantCulture);
    }

    static string JsonEscape(string s)
    {
        return (s ?? "").Replace("\\", "\\\\").Replace("\"", "\\\"");
    }

    static int Main(string[] args)
    {
        try {
            bool list = false;
            bool inquire = false;
            string checkMac = null;
            string discoverSdp = null;
            string helloNonce = null;
            string[] wrapArgs = null;
            for (int i = 0; i < args.Length; i++) {
                if (args[i] == "--list") list = true;
                else if (args[i] == "--inquire") { list = true; inquire = true; }
                else if (args[i] == "--probe-rfcomm" && i + 1 < args.Length) checkMac = args[++i];
                else if (args[i] == "--find-surroundlink") discoverSdp = "all";
                else if (args[i] == "--host-hello" && i + 1 < args.Length) helloNonce = args[++i];
                else if (args[i] == "--verify-and-wrap" && i + 4 < args.Length) {
                    wrapArgs = new[] { args[i + 1], args[i + 2], args[i + 3], args[i + 4] };
                    i += 4;
                }
            }
            if (helloNonce != null) return HostHello(helloNonce);
            if (wrapArgs != null) return VerifyAndWrap(wrapArgs[0], wrapArgs[1], wrapArgs[2], wrapArgs[3]);
            if (checkMac != null) return ProbeRfcomm(checkMac);
            if (discoverSdp != null) return FindSurroundLinkDevices();
            if (list) return ListDevices(inquire);
            Console.Error.WriteLine("Usage: BluetoothHelper --list [--inquire] | --find-surroundlink | --probe-rfcomm <MAC>");
            return 1;
        } catch (Exception ex) {
            Console.Error.WriteLine("BT_ERR: " + ex.Message);
            return 1;
        }
    }

    static int ListDevices(bool inquire)
    {
        var sp = new BLUETOOTH_DEVICE_SEARCH_PARAMS {
            dwSize = (uint)Marshal.SizeOf(typeof(BLUETOOTH_DEVICE_SEARCH_PARAMS)),
            fReturnAuthenticated = true,
            fReturnRemembered = true,
            fReturnUnknown = inquire,
            fReturnConnected = true,
            fIssueInquiry = inquire,
            cTimeoutMultiplier = (byte)(inquire ? 3 : 0),
            hRadio = IntPtr.Zero
        };
        var info = new BLUETOOTH_DEVICE_INFO {
            dwSize = (uint)Marshal.SizeOf(typeof(BLUETOOTH_DEVICE_INFO))
        };
        IntPtr hFind = BluetoothFindFirstDevice(ref sp, ref info);
        if (hFind == IntPtr.Zero) return 0;
        try {
            do {
                Console.WriteLine(string.Format(
                    CultureInfo.InvariantCulture,
                    "{{\"address\":\"{0}\",\"name\":\"{1}\",\"authenticated\":{2},\"connected\":{3},\"remembered\":{4}}}",
                    FormatMac(info.Address),
                    JsonEscape(info.szName),
                    info.fAuthenticated ? "true" : "false",
                    info.fConnected ? "true" : "false",
                    info.fRemembered ? "true" : "false"));
            } while (BluetoothFindNextDevice(hFind, ref info));
        } finally {
            BluetoothFindDeviceClose(hFind);
        }
        return 0;
    }

    static T Await<T>(IAsyncOperation<T> op)
    {
        using (var ev = new ManualResetEventSlim(false)) {
            op.Completed = (o, s) => ev.Set();
            ev.Wait();
            return op.GetResults();
        }
    }

    static int FindSurroundLinkDevices()
    {
        string selector = RfcommDeviceService.GetDeviceSelector(RfcommServiceId.FromUuid(ServiceUuid));
        var infos = Await(DeviceInformation.FindAllAsync(selector));
        foreach (var di in infos) {
            try {
                using (var svc = Await(RfcommDeviceService.FromIdAsync(di.Id))) {
                    if (svc != null && svc.Device != null) {
                        string mac = FormatMac(svc.Device.BluetoothAddress);
                        Console.WriteLine(string.Format(
                            CultureInfo.InvariantCulture,
                            "{{\"address\":\"{0}\",\"name\":\"{1}\",\"serviceName\":\"{2}\"}}",
                            mac,
                            JsonEscape(svc.Device.Name),
                            JsonEscape(svc.ConnectionServiceName)));
                    }
                }
            } catch { }
        }
        return 0;
    }

    static int ProbeRfcomm(string mac)
    {
        ulong addr = ParseMac(mac);
        using (var dev = Await(BluetoothDevice.FromBluetoothAddressAsync(addr))) {
            if (dev == null) {
                Console.Error.WriteLine("Bluetooth device not found: " + mac);
                return 2;
            }
            var res = Await(dev.GetRfcommServicesForIdAsync(RfcommServiceId.FromUuid(ServiceUuid), BluetoothCacheMode.Uncached));
            if (res.Services.Count == 0) {
                Console.Error.WriteLine("SurroundLink RFCOMM service not advertised on " + dev.Name);
                return 3;
            }
            int ch = ResolveSdpChannel(mac);
            Console.WriteLine(string.Format(
                CultureInfo.InvariantCulture,
                "{{\"address\":\"{0}\",\"name\":\"{1}\",\"channel\":{2}}}",
                FormatMac(dev.BluetoothAddress),
                JsonEscape(dev.Name),
                ch));
            return 0;
        }
    }

    static int ResolveSdpChannel(string mac)
    {
        byte[] wsaData = new byte[512];
        if (WSAStartup(0x0202, wsaData) != 0) return -1;
        try {
            Guid svcGuid = ServiceUuid;
            IntPtr pGuid = Marshal.AllocHGlobal(16);
            Marshal.Copy(svcGuid.ToByteArray(), 0, pGuid, 16);
            try {
                var qs = new WSAQUERYSET {
                    dwSize = (uint)Marshal.SizeOf(typeof(WSAQUERYSET)),
                    lpszContext = "(" + mac + ")",
                    lpServiceClassId = pGuid,
                    dwNameSpace = 16 // NS_BTH
                };
                IntPtr hLookup;
                // LUP_FLUSHCACHE (0x1000) | LUP_RETURN_ADDR (0x0100)
                if (WSALookupServiceBegin(ref qs, 0x1100, out hLookup) != 0) return -1;
                try {
                    int bufLen = 4096;
                    IntPtr pBuf = Marshal.AllocHGlobal(bufLen);
                    try {
                        if (WSALookupServiceNext(hLookup, 0x0100, ref bufLen, pBuf) == 0) {
                            var outQs = Marshal.PtrToStructure<WSAQUERYSET>(pBuf);
                            if (outQs.dwNumberOfCsAddrs > 0 && outQs.lpcsaBuffer != IntPtr.Zero) {
                                // CSADDR_INFO: RemoteAddr is at offset 16 (on x64: iSockaddrLength @0, pSockaddr @8, RemoteAddr.pSockaddr @16)
                                IntPtr remoteAddrPtr = Marshal.ReadIntPtr(outQs.lpcsaBuffer, 16);
                                if (remoteAddrPtr != IntPtr.Zero) {
                                    // SOCKADDR_BTH: ushort family(0..1), ulong btAddr(2..9), Guid svcId(10..25), ulong port(26..33) (packed! pack=1)
                                    // Actually in Win32 ws2bth.h SOCKADDR_BTH uses #include <pshpack1.h>!
                                    uint port = (uint)Marshal.ReadInt64(remoteAddrPtr, 26);
                                    if (port >= 1 && port <= 30) return (int)port;
                                }
                            }
                        }
                    } finally { Marshal.FreeHGlobal(pBuf); }
                } finally { WSALookupServiceEnd(hLookup); }
            } finally { Marshal.FreeHGlobal(pGuid); }
        } finally { WSACleanup(); }
        return -1;
    }

    static RSACryptoServiceProvider HostIdentity()
    {
        var csp = new CspParameters(24) { KeyContainerName = "STC.SurroundLink.Pairing.v1" };
        return new RSACryptoServiceProvider(2048, csp);
    }

    static string Sha256Hex(string s)
    {
        using (var h = SHA256.Create())
            return BitConverter.ToString(h.ComputeHash(Encoding.UTF8.GetBytes(s))).Replace("-", "");
    }

    static int HostHello(string nonce)
    {
        using (var id = HostIdentity()) {
            string hostMod = Convert.ToBase64String(id.ExportParameters(false).Modulus);
            string nameB64 = Convert.ToBase64String(Encoding.UTF8.GetBytes(Environment.MachineName));
            string body = "SLB_HELLO|" + nameB64 + "|" + hostMod + "|" + nonce;
            string sig = Convert.ToBase64String(id.SignData(Encoding.UTF8.GetBytes(body), "SHA256"));
            Console.WriteLine(string.Format(
                CultureInfo.InvariantCulture,
                "{{\"line\":\"{0}\",\"hostMod\":\"{1}\",\"hostFp\":\"{2}\"}}",
                JsonEscape(body + "|" + sig),
                JsonEscape(hostMod),
                Sha256Hex(hostMod)));
        }
        return 0;
    }

    static int VerifyAndWrap(string phoneMod, string signedBodyB64, string sigB64, string secretB64)
    {
        byte[] modBytes = Convert.FromBase64String(phoneMod);
        if (modBytes.Length != 256) throw new FormatException("Invalid RSA modulus");
        using (var phoneRsa = new RSACryptoServiceProvider { PersistKeyInCsp = false }) {
            phoneRsa.ImportParameters(new RSAParameters { Modulus = modBytes, Exponent = new byte[] { 1, 0, 1 } });
            byte[] signedBody = Convert.FromBase64String(signedBodyB64);
            byte[] sig = Convert.FromBase64String(sigB64);
            if (!phoneRsa.VerifyData(signedBody, "SHA256", sig)) {
                Console.Error.WriteLine("Phone Bluetooth signature verification failed");
                return 4;
            }
            byte[] secret = Convert.FromBase64String(secretB64);
            string encB64 = Convert.ToBase64String(phoneRsa.Encrypt(secret, true));
            string bodyStr = Encoding.UTF8.GetString(signedBody);
            string[] parts = bodyStr.Split('|');
            string nonce = parts.Length >= 4 ? parts[3] : "";
            using (var hostRsa = HostIdentity()) {
                string hostMod = Convert.ToBase64String(hostRsa.ExportParameters(false).Modulus);
                string keyBody = "SLB_KEY|" + nonce + "|" + encB64;
                string keySig = Convert.ToBase64String(hostRsa.SignData(Encoding.UTF8.GetBytes(keyBody), "SHA256"));
                string code = Sha256Hex(hostMod + "|" + phoneMod + "|" + nonce).Substring(0, 8);
                Console.WriteLine(string.Format(
                    CultureInfo.InvariantCulture,
                    "{{\"keyLine\":\"{0}\",\"phoneFp\":\"{1}\",\"code\":\"{2}\"}}",
                    JsonEscape(keyBody + "|" + keySig),
                    Sha256Hex(phoneMod),
                    code));
            }
        }
        return 0;
    }
}
