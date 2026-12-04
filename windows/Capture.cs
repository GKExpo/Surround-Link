using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;

// Methods follow the native COM vtable order. Unused slots are never called.
[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IEndpoints {
    void EnumAudioEndpoints(int dataFlow, int stateMask, out IEndpointCollection devices);
    void GetDefaultAudioEndpoint(int flow, int role, out IEndpoint device);
    void GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IEndpoint device);
}
[ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IEndpointCollection {
    void GetCount(out uint count);
    void Item(uint index, out IEndpoint device);
}
[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IEndpoint {
    void Activate(ref Guid id, int context, IntPtr args, [MarshalAs(UnmanagedType.IUnknown)] out object client);
    void OpenPropertyStore(int access, out IPropStore props);
    void GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
}
[StructLayout(LayoutKind.Sequential)]
struct PropKey {
    public Guid fmtid;
    public uint pid;
}
[StructLayout(LayoutKind.Explicit)]
struct PropVar {
    [FieldOffset(0)] public ushort vt;
    [FieldOffset(8)] public IntPtr ptr;
}
[ComImport, Guid("886d8eeb-8cf2-4446-8d02-cdba1dbdcf99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IPropStore {
    void GetCount(out uint c);
    void GetAt(uint i, out PropKey k);
    void GetValue(ref PropKey k, out PropVar v);
}
[ComImport, Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudio {
    void Initialize(int share, uint flags, long duration, long periodicity, IntPtr format, IntPtr session);
    void GetBufferSize(out uint frames);
    void GetStreamLatency(out long latency);
    void GetCurrentPadding(out uint padding);
    void IsFormatSupported();
    void GetMixFormat(out IntPtr format);
    void GetDevicePeriod(out long defaultPeriod, out long minPeriod);
    void Start();
    void Stop();
    void Reset();
    void SetEventHandle(IntPtr eventHandle);
    void GetService(ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object service);
}
[ComImport, Guid("7ED4EE07-8E67-4CD4-8C1A-2B7A5987AD42"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudio3 {
    void Initialize(int share, uint flags, long duration, long periodicity, IntPtr format, IntPtr session);
    void GetBufferSize(out uint frames);
    void GetStreamLatency(out long latency);
    void GetCurrentPadding(out uint padding);
    void IsFormatSupported();
    void GetMixFormat(out IntPtr format);
    void GetDevicePeriod(out long defaultPeriod, out long minPeriod);
    void Start();
    void Stop();
    void Reset();
    void SetEventHandle(IntPtr eventHandle);
    void GetService(ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object service);
    void IsOffloadCapable();
    void SetClientProperties();
    void GetBufferSizeLimits();
    void GetSharedModeEnginePeriod(IntPtr format, out uint defPeriod, out uint fundPeriod, out uint minPeriod, out uint maxPeriod);
}
[ComImport, Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IPackets {
    void GetBuffer(out IntPtr data, out uint frames, out uint flags, IntPtr position, IntPtr counter);
    void ReleaseBuffer(uint frames);
    void GetNextPacketSize(out uint frames);
}

class Capture
{
    [DllImport("winmm.dll")] static extern uint timeBeginPeriod(uint period);
    [DllImport("winmm.dll")] static extern uint timeEndPeriod(uint period);
    [DllImport("avrt.dll", CharSet = CharSet.Unicode)] static extern IntPtr AvSetMmThreadCharacteristics(string taskName, out uint taskIndex);
    [DllImport("avrt.dll")] static extern bool AvRevertMmThreadCharacteristics(IntPtr avrtHandle);
    [DllImport("ole32.dll")] static extern int PropVariantClear(ref PropVar pvar);

    static readonly Guid PKEY_Friendly_Fmt = new Guid("A45C254E-DF1C-4EFD-8020-67D146A850E0");

    static int Main(string[] args)
    {
        try {
            bool listDevices = false;
            bool micMode = false;
            string deviceId = null;
            string outWav = null;
            double seconds = 2.0;
            int bufferMs = 20;

            for (int i = 0; i < args.Length; i++) {
                string a = args[i];
                if (a == "--list-devices") listDevices = true;
                else if (a == "--mic") micMode = true;
                else if (a == "--device" && i + 1 < args.Length) deviceId = args[++i];
                else if (a == "--out" && i + 1 < args.Length) outWav = args[++i];
                else if (a == "--seconds" && i + 1 < args.Length) seconds = double.Parse(args[++i], CultureInfo.InvariantCulture);
                else if (a == "--buffer-ms" && i + 1 < args.Length) bufferMs = Math.Max(10, Math.Min(100, int.Parse(args[++i], CultureInfo.InvariantCulture)));
            }

            if (listDevices) {
                ListDevices();
                return 0;
            }
            if (micMode) {
                if (string.IsNullOrEmpty(outWav)) throw new ArgumentException("--mic requires --out <wav_path>");
                RecordMic(deviceId, seconds, outWav);
                return 0;
            }
            RunLoopback(deviceId, bufferMs);
            return 0;
        }
        catch (Exception ex) {
            Console.Error.WriteLine("WASAPI: " + ex.Message);
            return 1;
        }
    }

    static string JsonEscape(string s)
    {
        if (s == null) return "";
        return s.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\r", "").Replace("\n", " ");
    }

    static string GetFriendlyName(IEndpoint ep)
    {
        IPropStore props;
        ep.OpenPropertyStore(0, out props);
        var key = new PropKey { fmtid = PKEY_Friendly_Fmt, pid = 14 };
        PropVar pv;
        props.GetValue(ref key, out pv);
        try {
            return pv.vt == 31 && pv.ptr != IntPtr.Zero ? (Marshal.PtrToStringUni(pv.ptr) ?? "Unknown Audio Device") : "Unknown Audio Device";
        } finally {
            PropVariantClear(ref pv);
        }
    }

    static bool IsVirtualCandidate(string name)
    {
        string lower = (name ?? "").ToLowerInvariant();
        return lower.Contains("surroundlink")
            || lower.Contains("vb-audio")
            || lower.Contains("cable input")
            || lower.Contains("virtual audio")
            || lower.Contains("steam streaming");
    }

    static void ListDevices()
    {
        var devices = (IEndpoints)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
        foreach (int flow in new[] { 0, 1 }) {
            string defaultId = "";
            try {
                IEndpoint defEp;
                devices.GetDefaultAudioEndpoint(flow, 1, out defEp);
                defEp.GetId(out defaultId);
            } catch { }

            IEndpointCollection col;
            devices.EnumAudioEndpoints(flow, 1, out col);
            uint count;
            col.GetCount(out count);
            for (uint i = 0; i < count; i++) {
                IEndpoint ep;
                col.Item(i, out ep);
                string id;
                ep.GetId(out id);
                string name = GetFriendlyName(ep);
                int rate = 48000, channels = 2;
                double minMs = 10.0, defMs = 10.0;
                try {
                    Guid g3 = typeof(IAudio3).GUID;
                    object obj;
                    ep.Activate(ref g3, 23, IntPtr.Zero, out obj);
                    var ac3 = (IAudio3)obj;
                    IntPtr fmt;
                    ac3.GetMixFormat(out fmt);
                    try {
                        channels = Marshal.ReadInt16(fmt, 2);
                        rate = Marshal.ReadInt32(fmt, 4);
                        uint dp, fp, minp, maxp;
                        ac3.GetSharedModeEnginePeriod(fmt, out dp, out fp, out minp, out maxp);
                        if (rate > 0) {
                            minMs = minp * 1000.0 / rate;
                            defMs = dp * 1000.0 / rate;
                        }
                    } finally {
                        Marshal.FreeCoTaskMem(fmt);
                    }
                } catch { }

                string line = string.Format(
                    CultureInfo.InvariantCulture,
                    "{{\"flow\":\"{0}\",\"id\":\"{1}\",\"name\":\"{2}\",\"default\":{3},\"rate\":{4},\"channels\":{5},\"minPeriodMs\":{6:F2},\"defaultPeriodMs\":{7:F2},\"virtualCandidate\":{8}}}",
                    flow == 0 ? "render" : "capture",
                    JsonEscape(id),
                    JsonEscape(name),
                    id == defaultId ? "true" : "false",
                    rate,
                    channels,
                    minMs,
                    defMs,
                    IsVirtualCandidate(name) ? "true" : "false");
                Console.WriteLine(line);
            }
        }
    }

    static IEndpoint ResolveEndpoint(IEndpoints devices, int flow, string deviceId)
    {
        IEndpoint endpoint;
        if (!string.IsNullOrEmpty(deviceId)) {
            devices.GetDevice(deviceId, out endpoint);
        } else {
            devices.GetDefaultAudioEndpoint(flow, 1, out endpoint);
        }
        return endpoint;
    }

    static void ParseMixFormat(IntPtr fmt, out int rate, out int channels, out int bits, out int tag, out int stride)
    {
        tag = (ushort)Marshal.ReadInt16(fmt);
        channels = Marshal.ReadInt16(fmt, 2);
        rate = Marshal.ReadInt32(fmt, 4);
        stride = Marshal.ReadInt16(fmt, 12);
        bits = Marshal.ReadInt16(fmt, 14);
        if (tag == 65534) tag = Marshal.ReadInt32(fmt, 24);
        if (channels < 1 || ((tag != 3 || bits != 32) && (tag != 1 || bits != 16)))
            throw new InvalidDataException("Requires a float32 or PCM16 audio endpoint.");
    }

    static void RunLoopback(string deviceId, int bufferMs)
    {
        var devices = (IEndpoints)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
        IEndpoint endpoint = ResolveEndpoint(devices, 0, deviceId);
        Guid id = typeof(IAudio).GUID;
        object service;
        endpoint.Activate(ref id, 23, IntPtr.Zero, out service);
        var client = (IAudio)service;
        IntPtr fmt;
        client.GetMixFormat(out fmt);
        int rate, channels, bits, tag, stride;
        long bufferHns = (long)bufferMs * 10000L;
        try {
            ParseMixFormat(fmt, out rate, out channels, out bits, out tag, out stride);
            client.Initialize(0, 0x20000, bufferHns, 0, fmt, IntPtr.Zero);
        } finally {
            Marshal.FreeCoTaskMem(fmt);
        }

        uint actualBufFrames = 0;
        long streamLatency = 0;
        try { client.GetBufferSize(out actualBufFrames); } catch { }
        try { client.GetStreamLatency(out streamLatency); } catch { }
        Console.Error.WriteLine(string.Format(
            CultureInfo.InvariantCulture,
            "CAPTURE_META rate={0} buf_frames={1} buf_ms={2:F2} stream_lat_ms={3:F2}",
            rate, actualBufFrames, actualBufFrames * 1000.0 / rate, streamLatency / 10000.0));

        id = typeof(IPackets).GUID;
        client.GetService(ref id, out service);
        var capture = (IPackets)service;
        var stdout = Console.OpenStandardOutput();
        byte[] rateBytes = BitConverter.GetBytes(rate);
        byte[] raw = new byte[4096];
        byte[] outBuf = new byte[4096];

        uint mmTask = 0;
        IntPtr mmHandle = IntPtr.Zero;
        try { mmHandle = AvSetMmThreadCharacteristics("Pro Audio", out mmTask); } catch { }
        timeBeginPeriod(1);
        client.Start();
        try {
            stdout.Write(rateBytes, 0, 4);
            stdout.Flush();
            for (;;) {
                uint frames, flags;
                IntPtr data;
                capture.GetNextPacketSize(out frames);
                if (frames == 0) { Thread.Sleep(1); continue; }
                capture.GetBuffer(out data, out frames, out flags, IntPtr.Zero, IntPtr.Zero);
                int rawLen = (int)frames * stride;
                if (raw.Length < rawLen) raw = new byte[rawLen];
                try {
                    if ((flags & 2) == 0) Marshal.Copy(data, raw, 0, rawLen);
                    else Array.Clear(raw, 0, rawLen);
                } finally {
                    capture.ReleaseBuffer(frames);
                }

                int outLen = (int)frames * 4;
                if (outBuf.Length < outLen) outBuf = new byte[outLen];
                int outPos = 0;
                for (int i = 0; i < rawLen; i += stride) {
                    for (int ch = 0; ch < 2; ch++) {
                        int p = i + Math.Min(ch, channels - 1) * bits / 8;
                        short sample = tag == 1
                            ? BitConverter.ToInt16(raw, p)
                            : (short)(Math.Max(-1f, Math.Min(1f, BitConverter.ToSingle(raw, p))) * 32767f);
                        outBuf[outPos++] = (byte)(sample & 0xFF);
                        outBuf[outPos++] = (byte)((sample >> 8) & 0xFF);
                    }
                }
                stdout.Write(outBuf, 0, outLen);
                stdout.Flush();
            }
        } finally {
            try { client.Stop(); } catch { }
            timeEndPeriod(1);
            if (mmHandle != IntPtr.Zero) {
                try { AvRevertMmThreadCharacteristics(mmHandle); } catch { }
            }
        }
    }

    static void RecordMic(string deviceId, double seconds, string outWav)
    {
        if (seconds <= 0.1 || seconds > 30.0) throw new ArgumentException("--seconds must be 0.1..30");
        var devices = (IEndpoints)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
        IEndpoint endpoint = ResolveEndpoint(devices, 1, deviceId);
        Guid id = typeof(IAudio).GUID;
        object service;
        endpoint.Activate(ref id, 23, IntPtr.Zero, out service);
        var client = (IAudio)service;
        IntPtr fmt;
        client.GetMixFormat(out fmt);
        int rate, channels, bits, tag, stride;
        try {
            ParseMixFormat(fmt, out rate, out channels, out bits, out tag, out stride);
            client.Initialize(0, 0, 200000, 0, fmt, IntPtr.Zero);
        } finally {
            Marshal.FreeCoTaskMem(fmt);
        }

        id = typeof(IPackets).GUID;
        client.GetService(ref id, out service);
        var capture = (IPackets)service;
        int targetFrames = (int)Math.Round(seconds * rate);
        int collected = 0;
        byte[] raw = new byte[4096];

        using (var pcmStream = new MemoryStream(targetFrames * 2)) {
            timeBeginPeriod(1);
            client.Start();
            Console.Error.WriteLine("MIC_START");
            Console.Error.Flush();
            try {
                while (collected < targetFrames) {
                    uint frames, flags;
                    IntPtr data;
                    capture.GetNextPacketSize(out frames);
                    if (frames == 0) { Thread.Sleep(1); continue; }
                    capture.GetBuffer(out data, out frames, out flags, IntPtr.Zero, IntPtr.Zero);
                    int rawLen = (int)frames * stride;
                    if (raw.Length < rawLen) raw = new byte[rawLen];
                    try {
                        if ((flags & 2) == 0) Marshal.Copy(data, raw, 0, rawLen);
                        else Array.Clear(raw, 0, rawLen);
                    } finally {
                        capture.ReleaseBuffer(frames);
                    }

                    int framesToKeep = Math.Min((int)frames, targetFrames - collected);
                    for (int f = 0; f < framesToKeep; f++) {
                        int i = f * stride;
                        double sum = 0.0;
                        for (int ch = 0; ch < channels; ch++) {
                            int p = i + ch * bits / 8;
                            double s = tag == 1
                                ? BitConverter.ToInt16(raw, p)
                                : Math.Max(-1f, Math.Min(1f, BitConverter.ToSingle(raw, p))) * 32767.0;
                            sum += s;
                        }
                        short mono = (short)Math.Max(-32768, Math.Min(32767, (int)Math.Round(sum / channels)));
                        pcmStream.WriteByte((byte)(mono & 0xFF));
                        pcmStream.WriteByte((byte)((mono >> 8) & 0xFF));
                    }
                    collected += framesToKeep;
                }
            } finally {
                try { client.Stop(); } catch { }
                timeEndPeriod(1);
            }

            byte[] pcmBytes = pcmStream.ToArray();
            using (var fs = File.Create(outWav))
            using (var bw = new BinaryWriter(fs, Encoding.ASCII)) {
                bw.Write(Encoding.ASCII.GetBytes("RIFF"));
                bw.Write(36 + pcmBytes.Length);
                bw.Write(Encoding.ASCII.GetBytes("WAVE"));
                bw.Write(Encoding.ASCII.GetBytes("fmt "));
                bw.Write(16);
                bw.Write((short)1); // PCM
                bw.Write((short)1); // Mono
                bw.Write(rate);
                bw.Write(rate * 2);
                bw.Write((short)2);
                bw.Write((short)16);
                bw.Write(Encoding.ASCII.GetBytes("data"));
                bw.Write(pcmBytes.Length);
                bw.Write(pcmBytes);
            }
        }
    }
}
