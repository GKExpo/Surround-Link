using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

// Methods follow the native COM vtable order. Unused slots are never called.
[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IEndpoints {
    void EnumAudioEndpoints();
    void GetDefaultAudioEndpoint(int flow, int role, out IEndpoint device);
}
[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IEndpoint {
    void Activate(ref Guid id, int context, IntPtr args, [MarshalAs(UnmanagedType.IUnknown)] out object client);
}
[ComImport, Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudio {
    void Initialize(int share, uint flags, long duration, long periodicity, IntPtr format, IntPtr session);
    void GetBufferSize();
    void GetStreamLatency();
    void GetCurrentPadding();
    void IsFormatSupported();
    void GetMixFormat(out IntPtr format);
    void GetDevicePeriod();
    void Start();
    void Stop();
    void Reset();
    void SetEventHandle();
    void GetService(ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object service);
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

    static int Main()
    {
        try { Run(); return 0; }
        catch (Exception ex) { Console.Error.WriteLine("WASAPI: " + ex.Message); return 1; }
    }
    static void Run()
    {
        var devices = (IEndpoints)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
        IEndpoint endpoint;
        devices.GetDefaultAudioEndpoint(0, 1, out endpoint);
        Guid id = typeof(IAudio).GUID;
        object service;
        endpoint.Activate(ref id, 23, IntPtr.Zero, out service);
        var client = (IAudio)service;
        IntPtr fmt;
        client.GetMixFormat(out fmt);
        int rate, channels, bits, tag, stride;
        try {
            tag = (ushort)Marshal.ReadInt16(fmt);
            channels = Marshal.ReadInt16(fmt, 2);
            rate = Marshal.ReadInt32(fmt, 4);
            stride = Marshal.ReadInt16(fmt, 12);
            bits = Marshal.ReadInt16(fmt, 14);
            if (tag == 65534) tag = Marshal.ReadInt32(fmt, 24);
            if (channels < 1 || (tag != 3 || bits != 32) && (tag != 1 || bits != 16))
                throw new InvalidDataException("Requires a float32 or PCM16 render endpoint.");
            client.Initialize(0, 0x20000, 1000000, 0, fmt, IntPtr.Zero);
        } finally { Marshal.FreeCoTaskMem(fmt); }
        id = typeof(IPackets).GUID;
        client.GetService(ref id, out service);
        var capture = (IPackets)service;
        var stdout = Console.OpenStandardOutput();
        byte[] rateBytes = BitConverter.GetBytes(rate);
        byte[] raw = new byte[4096];
        byte[] outBuf = new byte[4096];

        timeBeginPeriod(1);
        client.Start();
        try {
            stdout.Write(rateBytes, 0, 4);
            stdout.Flush();
            for (;;) {
                uint frames, flags;
                IntPtr data;
                capture.GetNextPacketSize(out frames);
                if (frames == 0) { Thread.Sleep(2); continue; }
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
        }
    }
}
