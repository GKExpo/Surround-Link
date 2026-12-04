"""Encrypted real-time UDP audio transport (SLU1 with AES-256-GCM)."""
import queue
import socket
import struct
import threading
import time
from crypto_gcm import Aes256Gcm
from .base import AudioTransport, CODEC_PCM

SLU1_HEADER = struct.Struct("!4s8sIQBB")  # 26 bytes
MAX_UDP_PAYLOAD = 1100  # Keeps packet + GCM tag strictly below 1200 B (zero IP fragmentation)


def build_nonce(session_id, seq):
    return session_id + struct.pack("!I", seq & 0xFFFFFFFF)


class UdpAudioTransport(AudioTransport):
    """Sends AEAD AES-256-GCM UDP audio datagrams alongside a reliable TLS control channel."""

    def __init__(self, bind_ip, udp_port, peer_addr, session_id, udp_key, tls_conn):
        if len(session_id) != 8:
            raise ValueError("session_id must be 8 bytes")
        self.name = "udp-aes-gcm"
        self.session_id = bytes(session_id)
        self.gcm = Aes256Gcm(udp_key)
        self.gcm_lock = threading.Lock()
        self.tls_conn = tls_conn
        self.tls_write_lock = threading.Lock()
        self.peer_addr = (peer_addr[0], int(peer_addr[1])) if peer_addr else None

        self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_SNDBUF, 65536)
        self.sock.bind((str(bind_ip), int(udp_port)))
        self.sock.settimeout(0.25)
        self.local_port = self.sock.getsockname()[1]

        if self.peer_addr is not None:
            # Open stateful outbound UDP pinhole on Windows Firewall (including Public hotspot profiles)
            try:
                self.sock.sendto(b"SLUH_HOST" + self.session_id, self.peer_addr)
            except OSError:
                pass

        self.packets_sent = 0
        self.bytes_sent = 0
        self.send_errors = 0
        self.closed = False
        self.control_rx = queue.Queue(maxsize=64)

        self._udp_rx_thread = threading.Thread(target=self._udp_rx_loop, daemon=True)
        self._udp_rx_thread.start()
        self._tls_rx_thread = threading.Thread(target=self._tls_rx_loop, daemon=True)
        self._tls_rx_thread.start()

    def _udp_rx_loop(self):
        """Accept client UDP punch / hello packet confirming NAT/firewall return path."""
        while not self.closed:
            try:
                data, addr = self.sock.recvfrom(256)
            except socket.timeout:
                continue
            except OSError:
                break
            if len(data) >= 12 and data[:4] == b"SLUH" and data[4:12] == self.session_id:
                self.peer_addr = addr
                try:
                    self.sock.sendto(b"SLUA" + self.session_id, addr)
                except OSError:
                    pass

    def _tls_rx_loop(self):
        """Handle asynchronous clock probes and latency reports over TLS TCP control."""
        buf = bytearray()
        while not self.closed:
            try:
                chunk = self.tls_conn.recv(4096)
            except socket.timeout:
                continue
            except OSError:
                break
            if not chunk:
                break
            buf.extend(chunk)
            while b"\n" in buf:
                idx = buf.index(b"\n")
                line = bytes(buf[:idx]).decode("utf-8", errors="replace").strip()
                del buf[: idx + 1]
                if not line:
                    continue
                if line.startswith("PROBE "):
                    parts = line.split()
                    if len(parts) >= 3:
                        t_recv = time.monotonic_ns() // 1000
                        probe_id = parts[1]
                        t_client = parts[2]
                        t_send = time.monotonic_ns() // 1000
                        self.send_control(f"PONG {probe_id} {t_client} {t_recv} {t_send}")
                else:
                    try:
                        self.control_rx.put_nowait(line)
                    except queue.Full:
                        pass

    def send_control(self, message):
        if self.closed or self.tls_conn is None:
            return
        data = (message.rstrip("\r\n") + "\n").encode("utf-8")
        with self.tls_write_lock:
            try:
                self.tls_conn.sendall(data)
            except OSError:
                self.closed = True

    def poll_control(self):
        try:
            return self.control_rx.get_nowait()
        except queue.Empty:
            return None

    def send_audio(self, seq, target_us, payload, codec_id=CODEC_PCM, flags=0):
        if self.closed or self.peer_addr is None:
            return
        if len(payload) > MAX_UDP_PAYLOAD:
            raise ValueError(f"UDP payload {len(payload)} exceeds non-fragmentation limit {MAX_UDP_PAYLOAD}")
        aad = SLU1_HEADER.pack(b"SLU1", self.session_id, seq & 0xFFFFFFFF, int(target_us), codec_id & 0xFF, flags & 0xFF)
        nonce = build_nonce(self.session_id, seq)
        with self.gcm_lock:
            sealed = self.gcm.seal(nonce, payload, aad=aad)
        pkt = aad + sealed
        try:
            self.sock.sendto(pkt, self.peer_addr)
            self.packets_sent += 1
            self.bytes_sent += len(pkt)
        except OSError:
            self.send_errors += 1

    def close(self):
        if not self.closed:
            self.send_control("BYE")
        self.closed = True
        try:
            self.sock.close()
        except OSError:
            pass
        with self.gcm_lock:
            self.gcm.close()
