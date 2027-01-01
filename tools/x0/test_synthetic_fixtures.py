import tempfile
import unittest
import wave
from pathlib import Path
from struct import iter_unpack

from generate_synthetic_fixtures import generate


class FixtureTest(unittest.TestCase):
    def test_reproducible_grid(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            generate(root)
            generate(root / "repeat")
            for bpm, period in [(90, 16000), (120, 12000), (150, 9600)]:
                path = root / f"{bpm}.wav"
                self.assertEqual(path.read_bytes(), (root / "repeat" / path.name).read_bytes())
                with wave.open(str(path)) as audio:
                    self.assertEqual(audio.getparams()[:4], (1, 2, 24000, 192000))
                    pcm = audio.readframes(192000)
                peaks = [i for i, (v,) in enumerate(iter_unpack("<h", pcm)) if v == 24000]
                self.assertEqual(peaks, list(range(0, 192000, period)))
