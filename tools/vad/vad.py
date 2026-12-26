#!/usr/bin/env python3
"""Silero VAD for FlowType: turns the official model into the app's weights file, and checks it.

    tools/vad/vad.py export silero_vad.onnx            # writes voice/src/main/assets/voice/silero_vad_v5.bin
    tools/vad/vad.py reference silero_vad.onnx clip.pcm OUT.txt   # the official model's probabilities (needs onnxruntime)
    tools/vad/vad.py compare silero_vad.onnx CLIP...   # the app's weights, run here, against the official model

The official model is silero_vad.onnx from https://github.com/snakers4/silero-vad, release v5.1.2 (MIT),
checked against SHA256 below. The app runs the same network in Kotlin (voice/.../SileroVad.kt);
see docs/VAD.md.
"""
import argparse, hashlib, struct, sys, wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
WEIGHTS = ROOT / "voice/src/main/assets/voice/silero_vad_v5.bin"
URL = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx"
SHA256 = "2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f"
MAGIC = b"FTVAD\x00\x01\x00"

# In the order the app reads them, with their shapes.
TENSORS = [
    ("stft.forward_basis_buffer", (258, 1, 256)),
    ("encoder.0.reparam_conv.weight", (128, 129, 3)), ("encoder.0.reparam_conv.bias", (128,)),
    ("encoder.1.reparam_conv.weight", (64, 128, 3)), ("encoder.1.reparam_conv.bias", (64,)),
    ("encoder.2.reparam_conv.weight", (64, 64, 3)), ("encoder.2.reparam_conv.bias", (64,)),
    ("encoder.3.reparam_conv.weight", (128, 64, 3)), ("encoder.3.reparam_conv.bias", (128,)),
    ("decoder.rnn.weight_ih", (512, 128)), ("decoder.rnn.weight_hh", (512, 128)),
    ("decoder.rnn.bias_ih", (512,)), ("decoder.rnn.bias_hh", (512,)),
    ("decoder.decoder.2.weight", (1, 128, 1)), ("decoder.decoder.2.bias", (1,)),
]
CONTEXT, FRAME = 64, 512


def official(path):
    """The 16 kHz weights from the official ONNX file, which keeps them as constants in an If branch."""
    data = Path(path).read_bytes()
    if hashlib.sha256(data).hexdigest() != SHA256:
        sys.exit(f"{path} is not the pinned silero_vad.onnx v5.1.2 ({URL})")
    import onnx
    from onnx import numpy_helper
    graph = onnx.load_from_string(data).graph
    branch = next(a.g for n in graph.node if n.op_type == "If" for a in n.attribute if a.name == "then_branch")
    found = {}
    for node in branch.node:
        if node.op_type == "Constant":
            name = node.output[0].split("Inline_0_")[-1].lstrip("_")
            if name in dict(TENSORS):
                found[name] = numpy_helper.to_array(node.attribute[0].t).astype("<f4")
    return {name: found[name].reshape(shape) for name, shape in TENSORS}


def write(weights, path):
    with open(path, "wb") as f:
        f.write(MAGIC)
        for name, shape in TENSORS:
            a = np.ascontiguousarray(weights[name], "<f4")
            assert a.shape == shape, (name, a.shape)
            f.write(struct.pack("<I", a.size)); f.write(a.tobytes())


def read(path=WEIGHTS):
    data = Path(path).read_bytes()
    assert data[:8] == MAGIC, "not a FlowType VAD file"
    at, out = 8, {}
    for name, shape in TENSORS:
        (n,) = struct.unpack_from("<I", data, at); at += 4
        assert n == int(np.prod(shape)), name
        out[name] = np.frombuffer(data, "<f4", n, at).reshape(shape); at += 4 * n
    assert at == len(data), "trailing bytes"
    return out


class Vad:
    """The network, one 32 ms frame at a time, as the app runs it."""

    def __init__(self, w):
        self.w = w; self.reset()

    def reset(self):
        self.h = np.zeros(128, np.float32); self.c = np.zeros(128, np.float32); self.context = np.zeros(CONTEXT, np.float32)

    @staticmethod
    def conv(x, w, b, stride, pad):
        x = np.pad(x, ((0, 0), (pad, pad))); k = w.shape[2]; n = (x.shape[1] - k) // stride + 1
        cols = np.stack([x[:, i * stride:i * stride + k] for i in range(n)], -1)
        y = np.einsum("oik,ikn->on", w, cols)
        return y if b is None else y + b[:, None]

    def __call__(self, frame):
        w = self.w
        x = np.concatenate([self.context, frame]).astype(np.float32); self.context = x[-CONTEXT:]
        x = np.concatenate([x, x[-CONTEXT - 1:-1][::-1]])  # reflect 64 samples on the right
        spec = self.conv(x[None], w["stft.forward_basis_buffer"], None, 128, 0)
        y = np.sqrt(spec[:129] ** 2 + spec[129:] ** 2)
        for i, stride in enumerate((1, 2, 2, 1)):
            y = np.maximum(self.conv(y, w[f"encoder.{i}.reparam_conv.weight"], w[f"encoder.{i}.reparam_conv.bias"], stride, 1), 0)
        g = w["decoder.rnn.weight_ih"] @ y[:, 0] + w["decoder.rnn.bias_ih"] + w["decoder.rnn.weight_hh"] @ self.h + w["decoder.rnn.bias_hh"]
        i, f, gg, o = np.split(g, 4); sig = lambda v: 1 / (1 + np.exp(-v))
        self.c = sig(f) * self.c + sig(i) * np.tanh(gg); self.h = sig(o) * np.tanh(self.c)
        out = w["decoder.decoder.2.weight"][0, :, 0] @ np.maximum(self.h, 0) + w["decoder.decoder.2.bias"][0]
        return float(sig(out))


def frames(audio):
    return [audio[i:i + FRAME] for i in range(0, len(audio) - FRAME + 1, FRAME)]


def load_audio(path):
    path = str(path)
    if path.endswith(".wav"):
        w = wave.open(path); assert w.getframerate() == 16000 and w.getnchannels() == 1 and w.getsampwidth() == 2, path
        raw = w.readframes(w.getnframes())
    else:
        raw = Path(path).read_bytes()
    return np.frombuffer(raw, "<i2").astype(np.float32) / 32768


def run_official(onnx_path, audio):
    import onnxruntime as ort
    session = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    state, context, out = np.zeros((2, 1, 128), np.float32), np.zeros(CONTEXT, np.float32), []
    for frame in frames(audio):
        x = np.concatenate([context, frame])[None].astype(np.float32); context = x[0, -CONTEXT:]
        p, state = session.run(None, {"input": x, "state": state, "sr": np.array(16000, np.int64)})
        out.append(float(p[0][0]))
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    e = sub.add_parser("export"); e.add_argument("onnx"); e.add_argument("--out", default=str(WEIGHTS))
    r = sub.add_parser("reference"); r.add_argument("onnx"); r.add_argument("clip"); r.add_argument("out")
    c = sub.add_parser("compare"); c.add_argument("onnx"); c.add_argument("clips", nargs="+")
    a = ap.parse_args(argv)
    if a.cmd == "export":
        write(official(a.onnx), a.out)
        print(f"wrote {a.out}, {Path(a.out).stat().st_size} bytes, sha256 {hashlib.sha256(Path(a.out).read_bytes()).hexdigest()}")
    elif a.cmd == "reference":
        official(a.onnx)  # checks the file
        probs = run_official(a.onnx, load_audio(a.clip))
        Path(a.out).write_text("".join(f"{p:.6f}\n" for p in probs))
    else:
        official(a.onnx)
        vad, worst, flips, n = Vad(read()), 0.0, 0, 0
        for clip in a.clips:
            audio = load_audio(clip); vad.reset()
            mine = [vad(f) for f in frames(audio)]
            theirs = run_official(a.onnx, audio)
            d = np.abs(np.array(mine) - np.array(theirs))
            worst = max(worst, float(d.max(initial=0))); flips += int(sum((x > 0.5) != (y > 0.5) for x, y in zip(mine, theirs))); n += len(mine)
        print(f"{len(a.clips)} clips, {n} frames of 32 ms: largest difference {worst:.2e}, decisions that differ at 0.5: {flips}")
        return 0 if worst < 1e-4 and flips == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
