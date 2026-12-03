# SL01 protocol
Default endpoint: the host-selected IPv4 interface, TCP 47832. Single active receiver. TLS 1.2 or later. The ticket is Base64 URL-safe encoding of 32 bytes of SHA-256 over the DER leaf certificate followed by 16 random bytes. The phone verifies the pin during TLS handshake before sending the token. Host identity and ticket change on process restart. Multibyte header integers are big-endian. Audio samples are little-endian signed PCM16 mono.

| Order | Sender | Data |
|---|---|---|
| 1 | Client | ASCII SL01 followed by 16-byte token |
| 2 | Host | ASCII OK on success; close on failure |
| 3 | Both | Five clock probes. Client sends byte 01. Host replies with signed int64 receive and send times in monotonic microseconds |
| 4 | Host | uint32 source sample rate (8000–192000 Hz) |
| 5 | Host | Repeated uint32 sequence, int64 target time in host microseconds, uint16 PCM byte count, then exactly that many bytes |
| 6 | Both | Zero-length frame with target zero and next expected sequence signals another set of five probes. Control frames consume no audio sequence number |
| 7 | Either | Close the connection to end the session. TCP EOF between headers is a clean end. Truncation inside a frame is an error |

Approximately 10 ms per frame. Sequence starts at zero and wraps modulo 2^32. Receiver validates continuity, positive timestamp, even length and bounded payload. Smallest-RTT probe estimates phone-minus-host time from the average of the two endpoint differences. Resync every 1000 audio frames and during capture silence. Probe timeouts end the session.

WAV target times use the source frame timeline plus configured presentation delay. Loopback timestamps reflect host consumption time. On Android, signed trim and a bounded 0–40 ms jitter allowance adjust the target. A queue-depth estimate accounts for frames already written to AudioTrack. Frames over 100 ms late are discarded. Accepted resync estimates apply a bounded ±0.2% playback-rate adjustment. These are initial engineering parameters, not measured precision guarantees.
