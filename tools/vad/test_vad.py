import tempfile, unittest
from pathlib import Path

import numpy as np

import vad

ROOT = Path(__file__).resolve().parents[2]


class VadTest(unittest.TestCase):
    def test_the_app_weights_match_the_official_model_on_the_public_clip(self):
        # The fixture holds the official model's probabilities (tools/vad/vad.py reference).
        expected = [float(x) for x in (ROOT / "voice/src/test/data/silero_self_test.txt").read_text().split()]
        model = vad.Vad(vad.read())
        mine = [model(f) for f in vad.frames(vad.load_audio(ROOT / "voice/src/main/assets/voice/self_test.pcm"))]
        self.assertEqual(len(expected), len(mine))
        self.assertLess(max(abs(a - b) for a, b in zip(mine, expected)), 1e-4)
        self.assertGreater(sum(p > 0.5 for p in mine), len(mine) // 2, "the clip is mostly speech")

    def test_silence_is_not_speech(self):
        model = vad.Vad(vad.read())
        self.assertTrue(all(model(np.zeros(512, np.float32)) < 0.1 for _ in range(60)))

    def test_the_file_round_trips(self):
        weights = {name: np.random.default_rng(1).standard_normal(shape).astype(np.float32) for name, shape in vad.TENSORS}
        with tempfile.TemporaryDirectory() as d:
            vad.write(weights, Path(d) / "w.bin")
            back = vad.read(Path(d) / "w.bin")
        for name, _ in vad.TENSORS:
            np.testing.assert_array_equal(weights[name], back[name])

    def test_only_the_pinned_model_is_accepted(self):
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / "x.onnx").write_bytes(b"not it")
            with self.assertRaises(SystemExit):
                vad.official(Path(d) / "x.onnx")


if __name__ == "__main__":
    unittest.main()
