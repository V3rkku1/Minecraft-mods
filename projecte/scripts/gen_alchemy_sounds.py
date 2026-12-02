"""Synthesizes the Circle Alchemy sound effects (mono .ogg, as Minecraft needs for positional sound).

Usage: python3 scripts/gen_alchemy_sounds.py   (needs numpy and ffmpeg with libvorbis)
Writes src/main/resources/assets/projecte/sounds/alchemy/*.ogg
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/projecte/sounds/alchemy")
rng = np.random.default_rng(7)


def t(sec):
    return np.arange(int(SR * sec)) / SR


def lowpass(x, cutoff):
    a = np.exp(-2 * np.pi * cutoff / SR)
    y = np.empty_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc = (1 - a) * v + a * acc
        y[i] = acc
    return y


def highpass(x, cutoff):
    return x - lowpass(x, cutoff)


def env(n, attack, decay):
    """Fast attack, exponential decay (seconds)."""
    s = np.arange(n) / SR
    return np.minimum(1, s / max(attack, 1e-4)) * np.exp(-s / decay)


def place(dst, src, at):
    i = int(at * SR)
    end = min(len(dst), i + len(src))
    dst[i:end] += src[: end - i]


def crackle(sec, density, cutoff=3000):
    """Electric crackle: random sharp sparks."""
    out = np.zeros(int(SR * sec))
    for _ in range(int(sec * density)):
        n = rng.integers(60, 400)
        spark = highpass(rng.standard_normal(n), cutoff) * env(n, 0.0002, n / SR / 4) * rng.uniform(0.3, 1)
        place(out, spark, rng.uniform(0, sec - n / SR))
    return out


def clap():
    out = np.zeros(int(SR * 0.9))
    for k, at in enumerate((0.0, 0.012, 0.022)):  # a real clap is a few quick slaps
        n = int(SR * 0.08)
        burst = lowpass(highpass(rng.standard_normal(n), 800), 6000) * env(n, 0.0005, 0.018) * (1 - 0.3 * k)
        place(out, burst, at)
    tail = crackle(0.7, 70) * np.linspace(1, 0, int(SR * 0.7)) * 0.5
    place(out, tail, 0.08)
    return out


def transmute():
    s = t(1.8)
    f = 180 + 500 * (s / s[-1]) ** 1.5  # rising sweep
    phase = 2 * np.pi * np.cumsum(f) / SR
    tone = sum(np.sin(phase * h) / h for h in (1, 2, 3, 5))
    shimmer = np.sin(2 * np.pi * 1320 * s) * (0.5 + 0.5 * np.sin(2 * np.pi * 9 * s))
    body = (tone * 0.5 + shimmer * 0.15) * np.minimum(1, s / 0.3) * np.exp(-np.maximum(0, s - 1.2) / 0.2)
    return body + crackle(1.8, 120) * 0.6


def zap():
    s = t(0.6)
    buzz = np.sign(np.sin(2 * np.pi * 120 * s)) * 0.15 * np.exp(-s / 0.25)
    return buzz + crackle(0.6, 260, 2500)


def spike():
    s = t(0.9)
    rumble = lowpass(rng.standard_normal(len(s)), 120) * 6 * np.exp(-s / 0.35)
    out = rumble
    n = int(SR * 0.15)
    crack = highpass(rng.standard_normal(n), 1500) * env(n, 0.0003, 0.03) * 0.3  # under the rumble, not over it
    place(out, crack, 0.12)
    place(out, crack * 0.6, 0.18)
    return out


def warn():
    s = t(0.9)
    out = np.zeros(len(s))
    beeps = [0.0, 0.25, 0.43, 0.56, 0.66, 0.74, 0.8]  # speeding up like a fuse
    for k, at in enumerate(beeps):
        n = int(SR * 0.06)
        bt = np.arange(n) / SR
        place(out, np.sin(2 * np.pi * (700 + 90 * k) * bt) * env(n, 0.002, 0.03), at)
    return out + crackle(0.9, 40) * 0.3


def blast():
    s = t(1.6)
    boom = lowpass(rng.standard_normal(len(s)), 400) * 5 * env(len(s), 0.002, 0.35)
    thump = np.sin(2 * np.pi * (60 * np.exp(-s / 0.3) + 30) * s) * env(len(s), 0.001, 0.25)
    return boom + thump * 0.8 + crackle(1.6, 60) * np.exp(-s / 0.4) * 0.5


def write(name, x):
    x = x / (np.max(np.abs(x)) + 1e-9) * 0.9
    pcm = (x * 32767).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
        path = f.name
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-ac", "1", "-c:a", "libvorbis", "-q:a", "4",
                    os.path.join(OUT, name + ".ogg")], check=True)
    os.remove(path)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for name, fn in [("clap", clap), ("transmute", transmute), ("zap", zap), ("spike", spike), ("warn", warn), ("blast", blast)]:
        write(name, fn())
        print("wrote", name)
