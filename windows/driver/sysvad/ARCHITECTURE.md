# SurroundLinkVAD Kernel/User-Mode IPC Architecture

## Endpoint Topology
- Single **WaveRT Render Endpoint** (`SurroundLink Virtual Audio (STC)`) supporting `48000 Hz`, 2 channels, `16-bit PCM` and `32-bit IEEE Float`.
- WaveRT cyclic buffer sized to `2 * period` frames with `5 ms` (`240 frames`) and `10 ms` (`480 frames`) hardware period notifications (`KSPROPERTY_RTAUDIO_BUFFER_WITH_NOTIFICATION`).

## Shared Memory & Notification Path
- When `SurroundLink` desktop service opens `\\?\SurroundLinkVAD`:
  1. Allocates a locked user/kernel ring section (`19200` frames = `400 ms` @ `48 kHz`) and dual-maps read-only into `host.py` / `SurroundLinkVADReader.dll`.
  2. Registers a manual-reset / auto-reset `HANDLE` event signaled inside the WaveRT DPC/timer notification whenever `>= 240` new frames are written.
  3. On reader disconnect (`IRP_MJ_CLOSE`), driver continues consuming Windows render clocks cleanly without stalling browser/video render threads.

## Glitch Avoidance & Power Management
- `Paged/NonPaged` pool discipline for IRQL <= `DISPATCH_LEVEL`.
- Modern Standby (`D0` <-> `D3`) handling so Windows sleeps cleanly without bugchecks (`DRIVER_POWER_STATE_FAILURE`).
- Verified with Driver Verifier + Static Driver Verifier (SDV) + Windows HLK before Hardware Dev Center attestation submission.
