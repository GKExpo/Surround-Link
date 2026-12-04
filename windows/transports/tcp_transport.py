"""Authenticated TLS TCP audio transport (SL01 legacy + SL02 TCP fallback)."""
import struct
from .base import AudioTransport, CODEC_PCM

LEGACY_HEADER = struct.Struct("!IqH")
SL02_HEADER = struct.Struct("!IqHB")


class TcpAudioTransport(AudioTransport):
    def __init__(self, tls_conn, frame_mode="sl01", stream=None):
        self.conn = tls_conn
        self.stream = stream
        self.frame_mode = frame_mode
        self.name = "tcp-sl01" if frame_mode == "sl01" else "tcp-sl02"
        self.packets_sent = 0
        self.bytes_sent = 0

    def send_audio(self, seq, target_us, payload, codec_id=CODEC_PCM, flags=0):
        if self.frame_mode == "sl01":
            pkt = LEGACY_HEADER.pack(seq & 0xFFFFFFFF, int(target_us), len(payload)) + payload
        else:
            pkt = SL02_HEADER.pack(seq & 0xFFFFFFFF, int(target_us), len(payload), codec_id & 0xFF) + payload
        self.conn.sendall(pkt)
        self.packets_sent += 1
        self.bytes_sent += len(pkt)

    def send_probe_marker(self, seq):
        if self.frame_mode == "sl01":
            self.conn.sendall(LEGACY_HEADER.pack(seq & 0xFFFFFFFF, 0, 0))
        else:
            self.conn.sendall(SL02_HEADER.pack(seq & 0xFFFFFFFF, 0, 0, 0))
