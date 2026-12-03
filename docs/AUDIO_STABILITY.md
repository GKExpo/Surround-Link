# SurroundLink Audio Stability Architecture

## 1. v0.2.0 Stuttering Root Cause Analysis
Owner physical testing on v0.2.0 revealed severe stuttering at `>= +150 ms` and `<= -150 ms` manual delay calibration. Source inspection and hardware diagnostics identified five compounding causes:
1. **Coupled Network & `AudioTrack` Write Thread:** `Receiver.java` previously read TCP packets and called `LockSupport.parkNanos()` + blocking `AudioTrack.write()` on the same thread. Waiting `>= 150 ms` starved `AudioTrack` (which only held a `100 ms` buffer) and triggered continuous underruns.
2. **Hard Negative-Delay Discard Cliff:** Subtracting `150–200 ms` in `Receiver.java` pushed `wait < -100 ms`, hitting `discarded++; continue;` and dropping every incoming frame until `AudioTrack` drained to empty.
3. **Zero Startup Prebuffering & Blocking Resync Probes:** `AudioTrack.play()` began with `0 ms` queued, and periodic 1000-frame clock probes paused the write loop for 5 network RTTs while snapping `offset`.
4. **Unsmoothed Slider Jumps:** Changing `liveTrimMs` immediately corrupted interarrival jitter EMA and forced abrupt timeline jumps.
5. **Windows Capture Timer Tick Burstiness:** `Capture.cs` slept with `Thread.Sleep(3)` under Windows' default ~15.6 ms timer tick and allocated per-packet arrays, producing `13–16 ms` network interarrival jitter on a `1.5 ms` RTT link.

## 2. v0.2.1 Decoupled Audio Pipeline

### Producer-Consumer Separation (`Receiver.java`)
- **Network Receiver Thread (`surround-net-rx`):** Reads `SL01` headers, updates clock probes via EMA (`DelayController.updateClockProbe()`), and pushes validated PCM16 bytes straight into `PcmRingBuffer` without ever parking or touching `AudioTrack`.
- **Urgent Audio Playback Worker (`surround-audio-out`):** Runs at `Process.THREAD_PRIORITY_URGENT_AUDIO`, prebuffers until `PcmRingBuffer` reaches `targetBufferMs`, starts `AudioTrack` (`>= 100 ms` hardware buffer), and writes fixed preallocated 10 ms `short[]` blocks continuously.

### Bounded `PcmRingBuffer`
- Preallocated `2,000 ms` circular `short[]` buffer (`96,000` samples at 48 kHz) — zero per-frame allocations.
- Fractional linear resampling (`0.95x–1.05x`) handles drift stabilization (`±0.2%`) and smooth delay slewing (`±1.2%`).
- Bounded overflow dropping (`maxAllowedSamples`) and 5 ms fade-out/fade-in underrun concealment (`concealedFrames`) prevent clicks and pops.

### Stability Profiles (`StabilityProfile.java`)
| Profile | Target Buffer | Behavior |
|---|---|---|
| `Automatic` (Default) | `80 ms` (`50–220 ms`) | Steps up `+20 ms` on sustained jitter (`>22 ms`) or underruns; steps down `-10 ms` only after `20 s` clean |
| `Ultra Low Latency` | `35 ms` | Experimental minimal buffering for ideal wireless conditions |
| `Low Latency` | `55 ms` | Fixed low-latency buffer |
| `Balanced` | `90 ms` | Fixed balanced buffer |
| `Smooth Audio` | `150 ms` | Fixed high-stability buffer comparable to consumer Bluetooth audio |
| `Maximum Stability` | `240 ms` | Maximum resilience for congested Wi-Fi |

### Windows Host Improvements (`Capture.cs`, `host.py`)
- `Capture.cs` enables `timeBeginPeriod(1)` (`winmm.dll`) with `Thread.Sleep(2)` and reuses preallocated byte buffers.
- `host.py` expands the capture queue to `120 ms` (`maxsize=12`) and uses sample-count-derived monotonic timestamps in WASAPI loopback mode (re-anchoring only across `>150 ms` silence gaps).
