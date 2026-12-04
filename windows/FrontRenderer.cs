using System;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IFrEndpoints {
    void EnumAudioEndpoints(int dataFlow, int stateMask, [MarshalAs(UnmanagedType.IUnknown)] out object devices);
    void GetDefaultAudioEndpoint(int flow, int role, out IFrEndpoint device);
    void GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IFrEndpoint device);
}
[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IFrEndpoint {
    void Activate(ref Guid id, int context, IntPtr args, [MarshalAs(UnmanagedType.IUnknown)] out object client);
}
[ComImport, Guid("7ED4EE07-8E67-4CD4-8C1A-2B7A5987AD42"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IFrAudioClient3 {
    void Initialize(int share, uint flags, long duration, long periodicity, IntPtr format, IntPtr session);
    void GetBufferSize(out uint frames);
    void GetStreamLatency(out long latency);
    void GetCurrentPadding(out uint padding);
    void IsFormatSupported(int share, IntPtr format, out IntPtr closest);
    void GetMixFormat(out IntPtr format);
    void GetDevicePeriod(out long defPeriod, out long minPeriod);
    void Start();
    void Stop();
    void Reset();
    void SetEventHandle(IntPtr eventHandle);
    void GetService(ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object service);
    void IsOffloadCapable();
    void SetClientProperties(IntPtr props);
    void GetBufferSizeLimits(IntPtr format, [MarshalAs(UnmanagedType.Bool)] bool eventDriven, out long minDur, out long maxDur);
    void GetSharedModeEnginePeriod(IntPtr format, out uint defPeriod, out uint fundPeriod, out uint minPeriod, out uint maxPeriod);
    void GetCurrentSharedModeEnginePeriod(out IntPtr currentFormat, out uint currentPeriod);
    void InitializeSharedAudioStream(uint flags, uint periodInFrames, IntPtr format, IntPtr session);
}
[ComImport, Guid("F294ACFC-3146-4483-A7BF-ADDCA7C260E2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IFrRenderClient {
    void GetBuffer(uint framesRequested, out IntPtr data);
    void ReleaseBuffer(uint framesWritten, uint flags);
}
[ComImport, Guid("CD63314F-3AAD-4494-824B-3B921FE54C09"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IFrClock {
    void GetFrequency(out ulong freq);
    void GetPosition(out ulong pos, out ulong qpc);
    void GetCharacteristics(out uint chars);
}

class FrontRenderer
{
    [DllImport("winmm.dll")] static extern uint timeBeginPeriod(uint period);
    [DllImport("winmm.dll")] static extern uint timeEndPeriod(uint period);
    [DllImport("avrt.dll", CharSet = CharSet.Unicode)] static extern IntPtr AvSetMmThreadCharacteristics(string taskName, out uint taskIndex);
    [DllImport("avrt.dll")] static extern bool AvRevertMmThreadCharacteristics(IntPtr avrtHandle);

    sealed class StereoRing
    {
        readonly float[] bufL;
        readonly float[] bufR;
        readonly int cap;
        long writePos;
        double readPos;
        bool prebuffering = true;
        int prebufferFrames;
        double targetFillFrames;
        long underruns;
        float lastL, lastR;

        public StereoRing(int rate, int initialPrebufferFrames)
        {
            cap = rate * 2; // 2 seconds capacity
            bufL = new float[cap];
            bufR = new float[cap];
            prebufferFrames = Math.Max(1, initialPrebufferFrames);
            targetFillFrames = prebufferFrames;
        }

        public void SetTargetFrames(int frames, bool allowJump)
        {
            lock (this) {
                targetFillFrames = Math.Max(prebufferFrames, Math.Min(cap - prebufferFrames, frames));
                double avail = writePos - readPos;
                if (allowJump && Math.Abs(avail - targetFillFrames) > cap / 32.0) {
                    double nextRead = writePos - targetFillFrames;
                    if (nextRead > writePos) nextRead = writePos;
                    if (writePos - nextRead > cap - 480) nextRead = writePos - (cap - 480);
                    readPos = nextRead;
                }
            }
        }

        public void WritePcm16(byte[] pcm, int byteCount, float gain)
        {
            int frames = byteCount / 4;
            if (frames <= 0) return;
            lock (this) {
                for (int i = 0; i < frames; i++) {
                    int idx = (int)(writePos % cap);
                    short l = (short)(pcm[i * 4] | (pcm[i * 4 + 1] << 8));
                    short r = (short)(pcm[i * 4 + 2] | (pcm[i * 4 + 3] << 8));
                    bufL[idx] = (l / 32768.0f) * gain;
                    bufR[idx] = (r / 32768.0f) * gain;
                    writePos++;
                }
                double maxKeep = Math.Max(targetFillFrames + Math.Max(480 * 4, 1920), prebufferFrames * 4);
                if (writePos - readPos > maxKeep) {
                    readPos = writePos - targetFillFrames;
                }
                if (prebuffering && (writePos - readPos) >= targetFillFrames) {
                    prebuffering = false;
                }
            }
        }

        public double AvailableFrames {
            get { lock (this) return Math.Max(0.0, writePos - readPos); }
        }

        public long Underruns {
            get { lock (this) return underruns; }
        }

        public void ReadStereoFloat(float[] outInterleaved, int frames, float masterGain)
        {
            lock (this) {
                double avail = writePos - readPos;
                if (prebuffering) {
                    if (avail < targetFillFrames) {
                        Array.Clear(outInterleaved, 0, frames * 2);
                        return;
                    }
                    prebuffering = false;
                }
                if (avail < frames) {
                    if (avail > 0) {
                        int whole = Math.Min(frames, (int)Math.Floor(avail));
                        for (int i = 0; i < whole; i++) {
                            int idx = (int)(((long)Math.Floor(readPos)) % cap);
                            float fade = whole > 8 ? (1.0f - (float)i / whole) : 0.0f;
                            outInterleaved[i * 2] = bufL[idx] * fade * masterGain;
                            outInterleaved[i * 2 + 1] = bufR[idx] * fade * masterGain;
                            readPos += 1.0;
                        }
                        for (int i = whole; i < frames; i++) {
                            outInterleaved[i * 2] = 0f;
                            outInterleaved[i * 2 + 1] = 0f;
                        }
                    } else {
                        Array.Clear(outInterleaved, 0, frames * 2);
                    }
                    underruns++;
                    prebuffering = true;
                    lastL = 0f;
                    lastR = 0f;
                    return;
                }

                double error = avail - targetFillFrames;
                double step = 1.0;
                if (Math.Abs(error) > 24.0) {
                    // Smooth +/-4% slew to eliminate front delay drift or adjust calibration cleanly
                    double corr = Math.Max(-0.04, Math.Min(0.04, error * 0.00012));
                    step = 1.0 + corr;
                }

                for (int i = 0; i < frames; i++) {
                    long p0 = (long)Math.Floor(readPos);
                    double frac = readPos - p0;
                    int i0 = (int)(p0 % cap);
                    int i1 = (int)((p0 + 1) % cap);
                    if (p0 + 1 >= writePos) i1 = i0;
                    float l = (float)(bufL[i0] + (bufL[i1] - bufL[i0]) * frac) * masterGain;
                    float r = (float)(bufR[i0] + (bufR[i1] - bufR[i0]) * frac) * masterGain;
                    outInterleaved[i * 2] = Math.Max(-1.0f, Math.Min(1.0f, l));
                    outInterleaved[i * 2 + 1] = Math.Max(-1.0f, Math.Min(1.0f, r));
                    readPos += step;
                }
                lastL = outInterleaved[(frames - 1) * 2];
                lastR = outInterleaved[(frames - 1) * 2 + 1];
            }
        }
    }

    static int Main(string[] args)
    {
        try {
            string deviceId = null;
            double delayMs = 0.0;
            float gain = 1.0f;
            bool framed = false;
            int inputRate = 48000;

            for (int i = 0; i < args.Length; i++) {
                string a = args[i];
                if (a == "--device" && i + 1 < args.Length) deviceId = args[++i];
                else if (a == "--delay-ms" && i + 1 < args.Length) delayMs = double.Parse(args[++i], CultureInfo.InvariantCulture);
                else if (a == "--gain" && i + 1 < args.Length) gain = float.Parse(args[++i], CultureInfo.InvariantCulture);
                else if (a == "--rate" && i + 1 < args.Length) inputRate = int.Parse(args[++i], CultureInfo.InvariantCulture);
                else if (a == "--framed") framed = true;
            }
            Run(deviceId, inputRate, delayMs, gain, framed);
            return 0;
        } catch (Exception ex) {
            Console.Error.WriteLine("FRONT_ERR: " + ex.Message);
            return 1;
        }
    }

    static void ReadExact(Stream s, byte[] buf, int count)
    {
        int off = 0;
        while (off < count) {
            int n = s.Read(buf, off, count - off);
            if (n <= 0) throw new EndOfStreamException();
            off += n;
        }
    }

    static void Run(string deviceId, int inputRate, double initialDelayMs, float initialGain, bool framed)
    {
        var enumerator = (IFrEndpoints)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
        IFrEndpoint endpoint;
        if (!string.IsNullOrEmpty(deviceId)) enumerator.GetDevice(deviceId, out endpoint);
        else enumerator.GetDefaultAudioEndpoint(0, 1, out endpoint);

        Guid g3 = typeof(IFrAudioClient3).GUID;
        object obj;
        endpoint.Activate(ref g3, 23, IntPtr.Zero, out obj);
        var client = (IFrAudioClient3)obj;

        IntPtr fmt;
        client.GetMixFormat(out fmt);
        int rate, channels, bits, tag, stride;
        uint bufFrames = 0;
        long streamLatHns = 0;
        uint periodFrames = 480;
        bool usedClient3 = false;

        try {
            tag = (ushort)Marshal.ReadInt16(fmt);
            channels = Marshal.ReadInt16(fmt, 2);
            rate = Marshal.ReadInt32(fmt, 4);
            stride = Marshal.ReadInt16(fmt, 12);
            bits = Marshal.ReadInt16(fmt, 14);
            if (tag == 65534) tag = Marshal.ReadInt32(fmt, 24);
            if (channels < 1 || ((tag != 3 || bits != 32) && (tag != 1 || bits != 16)))
                throw new InvalidDataException("Front device mix format must be float32 or PCM16.");

            const uint AUDCLNT_STREAMFLAGS_EVENTCALLBACK = 0x00040000;
            uint defP, fundP, minP, maxP;
            try {
                client.GetSharedModeEnginePeriod(fmt, out defP, out fundP, out minP, out maxP);
                periodFrames = minP > 0 ? minP : defP;
                client.InitializeSharedAudioStream(AUDCLNT_STREAMFLAGS_EVENTCALLBACK, periodFrames, fmt, IntPtr.Zero);
                usedClient3 = true;
            } catch {
                long defHns, minHns;
                client.GetDevicePeriod(out defHns, out minHns);
                long dur = Math.Max(minHns, 100000);
                client.Initialize(0, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, dur, 0, fmt, IntPtr.Zero);
                periodFrames = (uint)Math.Max(64, (int)(dur * rate / 10000000L));
            }
        } finally {
            Marshal.FreeCoTaskMem(fmt);
        }

        client.GetBufferSize(out bufFrames);
        try { client.GetStreamLatency(out streamLatHns); } catch { }

        Guid gRender = typeof(IFrRenderClient).GUID;
        object renderObj;
        client.GetService(ref gRender, out renderObj);
        var renderClient = (IFrRenderClient)renderObj;

        var audioEvent = new AutoResetEvent(false);
        client.SetEventHandle(audioEvent.SafeWaitHandle.DangerousGetHandle());

        double periodMs = periodFrames * 1000.0 / rate;
        double bufMs = bufFrames * 1000.0 / rate;
        int safetyFrames = (int)Math.Max(periodFrames * 3, Math.Ceiling(rate * 0.030));
        double hwLatMs = Math.Max(bufMs, streamLatHns / 10000.0) + (safetyFrames * 1000.0 / rate);
        Console.Error.WriteLine(string.Format(
            CultureInfo.InvariantCulture,
            "FRONT_META rate={0} ch={1} client3={2} period_frames={3} period_ms={4:F2} buf_frames={5} buf_ms={6:F2} hw_latency_ms={7:F2}",
            rate, channels, usedClient3 ? 1 : 0, periodFrames, periodMs, bufFrames, bufMs, hwLatMs));
        Console.Error.Flush();

        var ring = new StereoRing(rate, safetyFrames);
        double liveDelayMs = Math.Max(0.0, Math.Min(500.0, initialDelayMs));
        float liveGain = Math.Max(0f, Math.Min(1f, initialGain));
        ring.SetTargetFrames(safetyFrames + (int)Math.Round(liveDelayMs * rate / 1000.0), true);

        bool inputDone = false;
        bool stop = false;
        object stateLock = new object();

        // Preallocate staging arrays for audio callback thread (zero alloc inside callback)
        float[] mixInterleaved = new float[Math.Max(4096, (int)bufFrames * 2)];
        float[] outDevFloat = new float[Math.Max(4096, (int)bufFrames * channels)];
        short[] outDevShort = new short[Math.Max(4096, (int)bufFrames * channels)];

        var stdin = Console.OpenStandardInput();
        var readerThread = new Thread(() => {
            byte[] hdr = new byte[12];
            byte[] pcm = new byte[rate * 4];
            try {
                if (framed) {
                    while (!Volatile.Read(ref stop)) {
                        ReadExact(stdin, hdr, 12);
                        int pcmBytes = BitConverter.ToInt32(hdr, 0);
                        int delayX10 = BitConverter.ToInt32(hdr, 4);
                        int gainQ15 = BitConverter.ToInt32(hdr, 8);
                        if (pcmBytes < 0) break;
                        double newDelay = Math.Max(0.0, Math.Min(500.0, delayX10 / 10.0));
                        lock (stateLock) {
                            liveGain = Math.Max(0f, Math.Min(1.5f, gainQ15 / 32768.0f));
                            if (Math.Abs(newDelay - liveDelayMs) >= 0.1) {
                                bool bigJump = Math.Abs(newDelay - liveDelayMs) > 60.0;
                                liveDelayMs = newDelay;
                                ring.SetTargetFrames(safetyFrames + (int)Math.Round(liveDelayMs * rate / 1000.0), bigJump);
                            }
                        }
                        if (pcmBytes > 0) {
                            if (pcm.Length < pcmBytes) pcm = new byte[pcmBytes];
                            ReadExact(stdin, pcm, pcmBytes);
                            ring.WritePcm16(pcm, pcmBytes, 1.0f);
                        }
                    }
                } else {
                    int blockBytes = Math.Max(40, inputRate / 100) * 4;
                    while (!Volatile.Read(ref stop)) {
                        int n = stdin.Read(pcm, 0, blockBytes);
                        if (n <= 0) break;
                        ring.WritePcm16(pcm, n, 1.0f);
                    }
                }
            } catch { }
            Volatile.Write(ref inputDone, true);
        }) { IsBackground = true };
        readerThread.Start();

        uint mmTask = 0;
        IntPtr mmHandle = IntPtr.Zero;
        try { mmHandle = AvSetMmThreadCharacteristics("Pro Audio", out mmTask); } catch { }
        timeBeginPeriod(1);

        // Prime initial silence
        IntPtr initData;
        renderClient.GetBuffer(bufFrames, out initData);
        renderClient.ReleaseBuffer(bufFrames, 2 /* AUDCLNT_BUFFERFLAGS_SILENT */);

        client.Start();
        long tick = 0;
        try {
            while (!Volatile.Read(ref stop)) {
                audioEvent.WaitOne(20);
                uint padding = 0;
                client.GetCurrentPadding(out padding);
                int avail = (int)(bufFrames - padding);
                if (avail <= 0) continue;

                float gNow;
                double dNow;
                lock (stateLock) { gNow = liveGain; dNow = liveDelayMs; }
                ring.ReadStereoFloat(mixInterleaved, avail, gNow);
                IntPtr dst;
                renderClient.GetBuffer((uint)avail, out dst);
                try {
                    if (tag == 3 && bits == 32) {
                        if (channels == 2) {
                            Marshal.Copy(mixInterleaved, 0, dst, avail * 2);
                        } else {
                            int needed = avail * channels;
                            if (outDevFloat.Length < needed) outDevFloat = new float[needed];
                            Array.Clear(outDevFloat, 0, needed);
                            for (int i = 0; i < avail; i++) {
                                outDevFloat[i * channels] = mixInterleaved[i * 2];
                                if (channels > 1) outDevFloat[i * channels + 1] = mixInterleaved[i * 2 + 1];
                            }
                            Marshal.Copy(outDevFloat, 0, dst, needed);
                        }
                    } else {
                        int needed = avail * channels;
                        if (outDevShort.Length < needed) outDevShort = new short[needed];
                        for (int i = 0; i < avail; i++) {
                            outDevShort[i * channels] = (short)Math.Max(-32768, Math.Min(32767, (int)Math.Round(mixInterleaved[i * 2] * 32767f)));
                            if (channels > 1) {
                                outDevShort[i * channels + 1] = (short)Math.Max(-32768, Math.Min(32767, (int)Math.Round(mixInterleaved[i * 2 + 1] * 32767f)));
                            }
                        }
                        Marshal.Copy(outDevShort, 0, dst, needed);
                    }
                } finally {
                    renderClient.ReleaseBuffer((uint)avail, 0);
                }

                tick++;
                if (tick % 50 == 0) {
                    double occMs = ring.AvailableFrames * 1000.0 / rate;
                    Console.Error.WriteLine(string.Format(
                        CultureInfo.InvariantCulture,
                        "FRONT_STATS occ_ms={0:F1} delay_ms={1:F1} hw_latency_ms={2:F2} underruns={3}",
                        occMs, dNow, hwLatMs, ring.Underruns));
                }
                if (Volatile.Read(ref inputDone) && ring.AvailableFrames < 48) {
                    break;
                }
            }
        } finally {
            Volatile.Write(ref stop, true);
            try { client.Stop(); } catch { }
            timeEndPeriod(1);
            if (mmHandle != IntPtr.Zero) {
                try { AvRevertMmThreadCharacteristics(mmHandle); } catch { }
            }
            audioEvent.Dispose();
        }
    }
}
