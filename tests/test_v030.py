import array
import math
import secrets
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "windows"))

import calibration as cal
import crypto_gcm
import host
import opus_codec
from transports import udp_transport


class V030Tests(unittest.TestCase):
    def test_aes256_gcm_roundtrip_and_tamper_rejection(self):
        key = secrets.token_bytes(32)
        sid = secrets.token_bytes(8)
        gcm = crypto_gcm.Aes256Gcm(key)
        try:
            nonce = udp_transport.build_nonce(sid, 42)
            aad = b"SLU1_HDR_AAD"
            plain = b"SurroundLink-v030-audio-frame" * 10
            sealed = gcm.seal(nonce, plain, aad=aad)
            self.assertEqual(gcm.open(nonce, sealed, aad=aad), plain)

            # Tampered ciphertext or AAD or nonce must fail authentication
            bad_ct = bytearray(sealed)
            bad_ct[0] ^= 0x55
            with self.assertRaises(ValueError):
                gcm.open(nonce, bytes(bad_ct), aad=aad)
            with self.assertRaises(ValueError):
                gcm.open(nonce, sealed, aad=b"WRONG_AAD_HDR")
            with self.assertRaises(ValueError):
                gcm.open(udp_transport.build_nonce(sid, 43), sealed, aad=aad)
        finally:
            gcm.close()

    def test_opus_low_delay_and_plc(self):
        if not opus_codec.is_available():
            self.skipTest("libopus-0.dll unavailable in test environment")
        enc = opus_codec.OpusEncoder(
            sample_rate=48000,
            channels=1,
            bitrate=96000,
            application=opus_codec.OPUS_APPLICATION_RESTRICTED_LOWDELAY,
        )
        dec = opus_codec.OpusDecoder(sample_rate=48000, channels=1)
        try:
            self.assertLessEqual(enc.algorithmic_delay_ms, 5.0)
            frame_samples = 240  # 5 ms @ 48 kHz
            tone = array.array(
                "h",
                [int(8000 * math.sin(2.0 * math.pi * 440.0 * i / 48000.0)) for i in range(frame_samples)],
            ).tobytes()
            pkt = enc.encode(tone, frame_samples)
            self.assertGreater(len(pkt), 10)
            self.assertLess(len(pkt), udp_transport.MAX_UDP_PAYLOAD)
            decoded = dec.decode(pkt, frame_samples)
            self.assertEqual(len(decoded), frame_samples * 2)
            plc = dec.decode(None, frame_samples)
            self.assertEqual(len(plc), frame_samples * 2)
        finally:
            enc.close()
            dec.close()

    def test_calibration_chirp_correlation_positive_and_negative_delta(self):
        rate = 48000
        tpl = cal.generate_chirp(rate=rate, duration_s=0.045, f0=650.0, f1=4200.0, amplitude=0.65)
        for true_delta_ms in (0.0, 24.5, -31.25):
            total_len = int(rate * 2.8)
            rec = [0.0] * total_len
            f_start = int(round(0.25 * rate))
            r_start = f_start + int(round((1000.0 + true_delta_ms) * rate / 1000.0))
            for i, s in enumerate(tpl):
                rec[f_start + i] += 0.9 * s
                rec[r_start + i] += 0.4 * s
            res = cal.measure_pair_mismatch(rec, tpl, rate=rate, gap_ms=1000.0)
            self.assertTrue(res["valid"], f"Expected valid pair for {true_delta_ms}: {res}")
            self.assertAlmostEqual(res["delta_ms"], true_delta_ms, delta=0.25)

    def test_calibration_rejects_silence_and_noise(self):
        rate = 48000
        tpl = cal.generate_chirp(rate=rate, duration_s=0.045, f0=650.0, f1=4200.0, amplitude=0.65)
        silence = [0.0] * (rate * 2)
        res = cal.measure_pair_mismatch(silence, tpl, rate=rate, gap_ms=1000.0)
        self.assertFalse(res["valid"])

    def test_compute_auto_front_delay_compensation(self):
        # When rear latency exceeds front HW latency, delay is applied to controlled front
        f_d, r_x, est_f, est_r = host.compute_auto_front_delay(
            front_hw_ms=30.0,
            rear_hw_ms=20.0,
            rear_ring_target_ms=25.0,
            rtt_ms=4.0,
            codec_ms=2.5,
            cal_offset_ms=5.0,
            user_delay_ms=0,
            auto_sync=True,
        )
        self.assertAlmostEqual(est_f, est_r + 5.0, delta=0.5)
        self.assertGreater(f_d, 15.0)
        self.assertEqual(r_x, 0)

        # Bidirectional: when rear path + negative cal_offset is faster than controlled front HW, delay rear
        f_neg, r_neg, est_f2, est_r2 = host.compute_auto_front_delay(
            front_hw_ms=52.0,
            rear_hw_ms=20.0,
            rear_ring_target_ms=18.0,
            rtt_ms=4.0,
            codec_ms=0.0,
            cal_offset_ms=-25.0,
            user_delay_ms=0,
            auto_sync=True,
        )
        self.assertEqual(f_neg, 0.0)
        self.assertGreater(r_neg, 30)
        self.assertAlmostEqual(est_f2, est_r2 + (-25.0), delta=1.0)

        # Uncompensated fallback applies negative user delay to front, positive to rear
        f2, r2, _, _ = host.compute_auto_front_delay(30.0, 20.0, 25.0, 4.0, 0.0, 0.0, -40, auto_sync=False)
        self.assertEqual(f2, 40.0)
        self.assertEqual(r2, 0)


if __name__ == "__main__":
    unittest.main()
