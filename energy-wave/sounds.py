"""Generates the mod's sound effects. Run: python3 sounds.py (needs numpy and ffmpeg)."""
import subprocess, tempfile, wave
import numpy as np

SR = 44100
rng = np.random.default_rng(7)
OUT = "src/main/resources/assets/energywave/sounds/"


def t(sec): return np.arange(int(SR * sec)) / SR


def noise(n, lo, hi):
    """Band-limited noise via FFT (circular, so it also loops seamlessly)."""
    spec = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / SR)
    spec[(f < lo) | (f > hi)] = 0
    x = np.fft.irfft(spec, n)
    return x / np.abs(x).max()


def sweep(tt, f0, f1):
    """Sine whose pitch glides exponentially from f0 to f1."""
    f = f0 * (f1 / f0) ** (tt / tt[-1])
    return np.sin(2 * np.pi * np.cumsum(f) / SR)


def save(name, x):
    x = x / np.abs(x).max() * 0.9
    with tempfile.NamedTemporaryFile(suffix=".wav") as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
            w.writeframes((x * 32767).astype(np.int16).tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", "5", OUT + name + ".ogg"], check=True)


# Charge (2 s): rising hum with a shimmering whine that pulses faster and faster.
tt = t(2.0)
hum = sum(sweep(tt, 55 * k, 220 * k) / k for k in (1, 2, 3, 4))
whine = sweep(tt, 600, 2400) * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(4 + 16 * tt / 2) / SR))
air = noise(len(tt), 2000, 9000) * (tt / 2) ** 2
save("charge", (hum * 0.6 + whine * 0.35 + air * 0.25) * np.minimum(1, tt / 0.15) * (0.4 + 0.6 * tt / 2))

# Fire (1.2 s): deep thump, falling zap and a rush of air.
tt = t(1.2)
thump = sweep(tt, 90, 30) * np.exp(-tt * 6)
zap = sweep(tt, 2500, 150) * np.exp(-tt * 4)
rush = noise(len(tt), 100, 6000) * np.exp(-tt * 3)
save("fire", (thump * 1.0 + zap * 0.5 + rush * 0.6) * np.minimum(1, tt / 0.005))

# Beam loop (2 s, seamless): roaring wall of energy. All frequencies fit whole cycles in 2 s.
tt = t(2.0)
wob = 1 + 0.3 * np.sin(2 * np.pi * 6 * tt)
roar = sum(np.sin(2 * np.pi * 70 * k * tt) / k for k in (1, 2, 3, 5)) * wob
buzz = np.sin(2 * np.pi * 1400 * tt + 3 * np.sin(2 * np.pi * 9 * tt)) * 0.25
save("beam", roar * 0.6 + buzz + noise(len(tt), 80, 5000) * 0.7)

# Blast (2.5 s): huge boom with a long rumbling tail.
tt = t(2.5)
boom = noise(len(tt), 20, 400) * np.exp(-tt * 1.8) + sweep(tt, 60, 25) * np.exp(-tt * 2.5)
crack = noise(len(tt), 1000, 8000) * np.exp(-tt * 12)
save("blast", (boom + crack * 0.5) * np.minimum(1, tt / 0.003))
