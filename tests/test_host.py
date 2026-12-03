import array
import contextlib
import hashlib
import io
import secrets
import socket
import ssl
import struct
import sys
import tempfile
import threading
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "windows"))
import host


class Processing(unittest.TestCase):
    def test_center_cancellation(self):
        self.assertEqual(host.rear(struct.pack("<hh", -200, -200), 1, 1), b"\0\0")

    def test_side_gain_and_polarity(self):
        signal = struct.pack("<hhhh", 2000, -2000, -2000, 2000)
        self.assertEqual(host.rear(signal, .5, .5), struct.pack("<hh", 500, -500))

    def test_truncated_header(self):
        with self.assertRaises(EOFError):
            host.read_exact(io.BytesIO(b"SL"), 20)

    def test_wrong_token(self):
        with self.assertRaises(ValueError):
            host.handshake(io.BytesIO(b"SL01" + bytes(16)), b"x" * 16)

    def test_finite_gain(self):
        for bad in ["nan", "inf", "-1", "1.01"]:
            with self.assertRaises(host.argparse.ArgumentTypeError):
                host.gain(bad)

    def test_dsp_modes_and_mute_ramp(self):
        stereo = struct.pack("<hh", 1000, -1000) * 480
        mono_center = struct.pack("<hh", 1200, 1200) * 480

        # Gaming keeps exact (L - R)/2 without filter attenuation
        gaming = array.array("h", host.process_rear(stereo, "Gaming", 1.0, 1.0, host.DspState("Gaming"), rate=48000))
        self.assertEqual(gaming[0], 1000)

        # Mirror passes (L + R)/2 even for centered mono material
        mirror = array.array("h", host.process_rear(mono_center, "Mirror", 0.0, 1.0, host.DspState("Mirror"), rate=48000))
        self.assertEqual(mirror[0], 1200)

        # Cinema and Music produce distinct filtered responses on high-frequency stereo side content
        alt = struct.pack("<hhhh", 2000, -2000, -2000, 2000) * 120
        cinema = host.process_rear(alt, "Cinema", 1.0, 1.0, host.DspState("Cinema"), rate=48000)
        music = host.process_rear(alt, "Music", 1.0, 1.0, host.DspState("Music"), rate=48000)
        anime = host.process_rear(alt, "Anime", 1.0, 1.0, host.DspState("Anime"), rate=48000)
        self.assertNotEqual(cinema, music)
        self.assertNotEqual(anime, music)

        # Muting ramps down to silence
        state = host.DspState("Gaming", muted=False)
        host.process_rear(stereo, "Gaming", 1.0, 1.0, state, rate=48000)
        state.set_muted(True)
        ramped = array.array("h", host.process_rear(stereo, "Gaming", 1.0, 1.0, state, rate=48000))
        self.assertGreater(abs(ramped[0]), abs(ramped[-1]))
        self.assertEqual(ramped[-1], 0)

    def test_chime_and_rms_and_desktop_commands(self):
        state = host.DspState("Cinema")
        args = SimpleNamespace(rear=0.75, intensity=0.8, delay=100)
        stop_event = threading.Event()
        self.assertTrue(host.apply_desktop_command("\ufeffMODE Mirror\n", args, state, stop_event))
        self.assertEqual(state.mode, "Mirror")
        self.assertTrue(host.apply_desktop_command("\ufeff0.400 0.700\n", args, state, stop_event))
        self.assertAlmostEqual(args.rear, 0.4)
        self.assertAlmostEqual(args.intensity, 0.7)
        self.assertTrue(host.apply_desktop_command("MODE Anime", args, state, stop_event))
        self.assertEqual(state.mode, "Anime")
        self.assertTrue(host.apply_desktop_command("0.500 0.600", args, state, stop_event))
        self.assertAlmostEqual(args.rear, 0.5)
        self.assertAlmostEqual(args.intensity, 0.6)
        self.assertTrue(host.apply_desktop_command("DELAY 140", args, state, stop_event))
        self.assertEqual(args.delay, 140)
        self.assertTrue(host.apply_desktop_command("DELAY -250", args, state, stop_event))
        self.assertEqual(args.delay, -250)
        self.assertTrue(host.apply_desktop_command("MUTE 1", args, state, stop_event))
        self.assertTrue(state.muted)
        self.assertTrue(host.apply_desktop_command("MUTE 0", args, state, stop_event))
        self.assertTrue(host.apply_desktop_command("TEST", args, state, stop_event))
        self.assertTrue(state.has_chime())
        silence = b"\x00" * (480 * 4)
        host.process_rear(silence, state.mode, 1.0, 1.0, state, rate=48000)
        chime_out = host.process_rear(silence, state.mode, 1.0, 1.0, state, rate=48000)
        self.assertGreater(host.pcm_rms(chime_out), 0.05)
        self.assertFalse(host.apply_desktop_command("STOP", args, state, stop_event))
        self.assertTrue(stop_event.is_set())


class Transport(unittest.TestCase):
    def test_tls_session_and_periodic_resync(self):
        with tempfile.TemporaryDirectory() as folder:
            ctx, pin = host.identity(folder)
        token = secrets.token_bytes(16)
        errors = []
        stereo = struct.pack("<hh", 321, -321) * 80
        chunks = iter([stereo] * 1001 + [b""])
        @contextlib.contextmanager
        def fake_source(_):
            yield 8000, lambda n: next(chunks)

        def serve():
            try:
                with listener.accept()[0] as raw, ctx.wrap_socket(raw, server_side=True) as tls:
                    tls.settimeout(5)
                    args = SimpleNamespace(wav=None, intensity=1, rear=1, delay=100)
                    with patch.object(host, "source", fake_source):
                        host.session(tls, token, args)
            except Exception as ex:
                errors.append(ex)

        def probes(tls, stream):
            for _ in range(5):
                tls.sendall(b"\x01")
                a, b = struct.unpack("!qq", host.read_exact(stream, 16))
                self.assertLessEqual(a, b)

        with socket.socket() as listener:
            listener.bind(("127.0.0.1", 0))
            listener.listen()
            worker = threading.Thread(target=serve, daemon=True)
            client = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
            client.check_hostname = False
            client.verify_mode = ssl.CERT_NONE
            try:
                connected = socket.create_connection(listener.getsockname(), 5)
            except PermissionError as error:
                self.skipTest("Local TCP connection restricted: " + str(error))
            worker.start()
            with connected as raw, client.wrap_socket(raw) as tls:
                self.assertEqual(hashlib.sha256(tls.getpeercert(True)).digest(), pin)
                tls.sendall(b"SL01" + token)
                with tls.makefile("rb") as stream:
                    self.assertEqual(host.read_exact(stream, 2), b"OK")
                    probes(tls, stream)
                    self.assertEqual(struct.unpack("!I", host.read_exact(stream, 4))[0], 8000)
                    for seq in range(1001):
                        packet = host.HEADER.unpack(host.read_exact(stream, host.HEADER.size))
                        if seq == 1000:
                            self.assertEqual(packet, (seq, 0, 0))
                            probes(tls, stream)
                            packet = host.HEADER.unpack(host.read_exact(stream, host.HEADER.size))
                        self.assertEqual((packet[0], packet[2]), (seq, 160))
                        self.assertGreater(packet[1], 0)
                        self.assertEqual(host.read_exact(stream, packet[2]), struct.pack("<h", 321) * 80)
                    self.assertEqual(stream.read(1), b"")
            worker.join(5)
            self.assertFalse(worker.is_alive())
            self.assertEqual(errors, [])
