import hashlib
import io
import secrets
import ssl
import struct
import tempfile
import threading
import unittest
from contextlib import contextmanager
from types import SimpleNamespace
from unittest.mock import patch
from test_host import host
from memory_tls import pair

class InMemorySession(unittest.TestCase):
    def test_1001_frames_and_resynchronization(self):
        with tempfile.TemporaryDirectory() as folder:
            ctx, pin = host.identity(folder)
        token = secrets.token_bytes(16)
        client_ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        client_ctx.check_hostname = False
        client_ctx.verify_mode = ssl.CERT_NONE
        server, client = pair(ctx, client_ctx)
        stereo = struct.pack("<hh", 321, -321) * 80
        blocks = iter([stereo] * 1001 + [b""])
        errors = []

        @contextmanager
        def source(_):
            yield 8000, lambda n: next(blocks)

        def serve():
            try:
                server.handshake()
                with patch.object(host, "source", source):
                    host.session(server, token, SimpleNamespace(wav=None, intensity=1, rear=1, delay=100))
            except Exception as error:
                errors.append(error)
            finally:
                server.end()

        def sync():
            for _ in range(5):
                client.sendall(b"\x01")
                b, c = struct.unpack("!qq", host.read_exact(client, 16))
                self.assertGreaterEqual(c, b)

        worker = threading.Thread(target=serve, daemon=True)
        worker.start()
        client.handshake()
        self.assertEqual(hashlib.sha256(client.session.getpeercert(True)).digest(), pin)
        client.sendall(b"SL01" + token)
        self.assertEqual(host.read_exact(client, 2), b"OK")
        sync()
        self.assertEqual(host.read_exact(client, 4), struct.pack("!I", 8000))
        for seq in range(1001):
            header = host.HEADER.unpack(host.read_exact(client, host.HEADER.size))
            if seq == 1000:
                self.assertEqual(header, (seq, 0, 0))
                sync()
                header = host.HEADER.unpack(host.read_exact(client, host.HEADER.size))
            number, target, size = header
            self.assertEqual(number, seq)
            self.assertGreater(target, 0)
            self.assertEqual(size, 160)
            self.assertEqual(host.read_exact(client, size), struct.pack("<h", 321) * 80)
        worker.join(5)
        self.assertFalse(worker.is_alive())
        self.assertEqual(errors, [])
