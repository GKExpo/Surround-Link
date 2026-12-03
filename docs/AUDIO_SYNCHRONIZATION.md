# SurroundLink Audio Synchronization & Delay Compensation

## 1. Separation of Delay Terms
`DelayController.java` separates independent timing domains rather than conflating them:
1. **Stability / Jitter Buffer Target (`50–240 ms`):** Absorbs Wi-Fi interarrival jitter without underruns.
2. **AudioTrack Hardware Buffer (`~100 ms` at 48 kHz mono):** Platform stream buffer owned by Android `AudioTrack`.
3. **User-Requested Delay (`-500` to `+500 ms`):** Relative front/rear calibration requested by the listener.
4. **Effective Applied Delay:** Physically achievable delay after applying mode constraints and smooth slewing.
5. **Clock Drift Correction (`±2000 ppm` / `±0.2%`):** PI occupancy controller compensating crystal clock mismatch between Dell and Galaxy.

## 2. Positive & Negative Delay Semantics

### System WASAPI Loopback Mode (Default)
Windows renders laptop front audio immediately before WASAPI loopback captures it. Therefore:
- **Positive delay (`+0` to `+500 ms`):** Fully supported. Android increases `PcmRingBuffer` target occupancy (`baseline + effectiveDelayMs`), delaying rear playback cleanly without starving `AudioTrack`.
- **Negative delay (`-1` to `-500 ms`):** Physically limited because the phone cannot play audio before Windows captures and transmits it. `DelayController` allows negative trim only down to a safe `25 ms` minimum receiver buffer (`minAllowed = -(baseline - 25)`), displays both **Requested** and **Effective** delay, and notifies the user when clamped—eliminating the v0.2.0 frame-drop stutter.

### Controlled Front/Rear WAV Mode (`host.py --wav`)
When `host.py` owns both front (`waveOut` via `front.py`) and rear (`SL01`) pipelines:
- Positive `--delay` (`0..+500 ms`) delays rear timestamps relative to front.
- Negative `--delay` (`-500..-1 ms`) delays **front** timestamps (`base + |delay|`) while keeping rear at `base`, preserving full receiver buffering while achieving true negative relative delay.

## 3. Smooth Real-Time Transitions
- Slider inputs are debounced (`120 ms`) on both WPF `Desktop.cs` and Compose `MainActivity.kt`.
- Adjustments `<= 120 ms` slew smoothly at `±1.2%` (`~12 ms/s`) while displaying `Adjusting synchronization`.
- Jumps `> 120 ms` trigger a single controlled `reanchorTo()` fade transition rather than prolonged pitch shifting or continuous stuttering.

## 4. Clock Probe Filtering & Drift Stabilization
- Every 1000 frames (and during silence), `Receiver.java` runs 5 clock probes on the network thread, rejecting outliers with `RTT > 40 ms` and smoothing `clockOffsetUs` (`0.2` EMA).
- A deadband (`±4 ms`) PI controller adjusts `PcmRingBuffer` read resampling rate (`±0.2%`) so long sessions neither accumulate latency nor drift into underruns.
