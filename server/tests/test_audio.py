import tempfile
import unittest
from pathlib import Path

import numpy as np

from lekha_server import audio

SR = audio.SAMPLE_RATE


def tone(seconds, amplitude, hz=220.0):
    t = np.arange(int(seconds * SR)) / SR
    # Slowly varying, so it is not a pure steady tone.
    return (amplitude * np.sin(2 * np.pi * hz * t) * (0.8 + 0.2 * np.sin(2 * np.pi * 3 * t))).astype(np.float32)


def hiss(seconds, amplitude=0.0005):
    rng = np.random.default_rng(1)
    return (rng.standard_normal(int(seconds * SR)) * amplitude).astype(np.float32)


def db(x):
    return 10 * np.log10(float((x ** 2).mean()) + 1e-12)


class AudioTest(unittest.TestCase):
    def setUp(self):
        # quiet voice (a far laptop), loud voice (the user), a long silence, quiet voice again
        self.parts = [tone(3, 0.01), tone(3, 0.3, 180), hiss(3), tone(3, 0.01, 260)]
        self.samples = np.concatenate(self.parts)
        self.cleaned = audio.clean(self.samples)

    def segment(self, x, index, from_s=1.5, to_s=3.0):
        start = sum(len(p) for p in self.parts[:index])
        return x[start + int(from_s * SR): start + int(to_s * SR)]

    def test_length_is_unchanged_so_time_marks_still_line_up(self):
        self.assertEqual(len(self.cleaned), len(self.samples))

    def test_quiet_and_loud_voices_end_up_close_in_loudness(self):
        before = db(self.segment(self.samples, 1)) - db(self.segment(self.samples, 0))
        quiet = db(self.segment(self.cleaned, 0))
        loud = db(self.segment(self.cleaned, 1))
        self.assertGreater(before, 25)
        self.assertLess(abs(loud - quiet), 6)
        self.assertGreater(quiet, -26)

    def test_long_silence_is_muted_but_its_edges_are_kept(self):
        start = len(self.parts[0]) + len(self.parts[1])
        inside = self.cleaned[start + SR: start + 2 * SR]
        self.assertTrue((inside == 0).all())
        edge = self.cleaned[start: start + int(0.1 * SR)]
        self.assertFalse((edge == 0).all())

    def test_nothing_goes_past_the_ceiling(self):
        loud = np.concatenate([tone(2, 0.9), tone(2, 0.9, 300)])
        self.assertLessEqual(float(np.abs(audio.clean(loud)).max()), audio.CEILING)

    def test_all_silence_is_left_alone(self):
        quiet = hiss(3, 0.00001)
        self.assertTrue(np.allclose(audio.clean(quiet), quiet))

    def test_prepare_writes_a_copy_and_keeps_the_original(self):
        with tempfile.TemporaryDirectory() as folder:
            original = Path(folder) / "2026-12-16-a.wav"
            audio.write_wav(original, self.samples)
            before = original.read_bytes()
            tidy = audio.prepare(str(original))
            self.assertNotEqual(tidy, str(original))
            self.assertTrue(Path(tidy).exists())
            self.assertEqual(original.read_bytes(), before)
            self.assertEqual(len(audio.read_wav(tidy)), len(self.samples))

    def test_prepare_falls_back_to_the_original_for_a_bad_file(self):
        with tempfile.TemporaryDirectory() as folder:
            bad = Path(folder) / "bad.wav"
            bad.write_bytes(b"RIFF" + b"\0" * 100)
            self.assertEqual(audio.prepare(str(bad)), str(bad))


if __name__ == "__main__":
    unittest.main()
