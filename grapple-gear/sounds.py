"""Generates the mod's sound effects. Run: python3 sounds.py (needs numpy and ffmpeg)."""
import subprocess, tempfile, wave
import numpy as np

SR = 44100
rng = np.random.default_rng(11)
OUT = "src/main/resources/assets/grapplegear/sounds/"


def t(sec): return np.arange(int(SR * sec)) / SR


def noise(n, lo, hi):
    """Band-limited noise via FFT (circular, so it also loops seamlessly)."""
    spec = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / SR)
    spec[(f < lo) | (f > hi)] = 0
    x = np.fft.irfft(spec, n)
    return x / np.abs(x).max()


def sweep(tt, f0, f1):
    f = f0 * (f1 / f0) ** (tt / tt[-1])
    return np.sin(2 * np.pi * np.cumsum(f) / SR)


def save(name, x):
    x = x / np.abs(x).max() * 0.9
    with tempfile.NamedTemporaryFile(suffix=".wav") as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
            w.writeframes((x * 32767).astype(np.int16).tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", "5", OUT + name + ".ogg"], check=True)


# Fire (0.5 s): spring-loaded twang plus the wire whipping out.
tt = t(0.5)
twang = sweep(tt, 1800, 500) * np.exp(-tt * 14)
whip = noise(len(tt), 1500, 9000) * np.exp(-((tt - 0.08) / 0.07) ** 2)
save("fire", twang * 0.6 + whip + sweep(tt, 160, 70) * np.exp(-tt * 20) * 0.5)

# Clank (0.5 s): metal hook biting into the block; inharmonic partials ring out.
tt = t(0.5)
ring = sum(np.sin(2 * np.pi * f * tt) * np.exp(-tt * d) for f, d in ((523, 9), (1187, 12), (2213, 16), (3571, 22)))
save("clank", ring + noise(len(tt), 200, 6000) * np.exp(-tt * 60) * 2)

# Reel (1 s, seamless loop): winch motor whine with a fast ratchet click.
tt = t(1.0)
motor = sum(np.sin(2 * np.pi * 180 * k * tt) / k for k in range(1, 7))
ratchet = noise(len(tt), 2000, 8000) * (np.sin(2 * np.pi * 30 * tt) > 0.9)
save("reel", motor * 0.5 + ratchet * 0.6 + np.sin(2 * np.pi * 900 * tt) * 0.15)

# Gas (0.7 s): pressurised hiss burst.
tt = t(0.7)
save("gas", noise(len(tt), 1200, 12000) * np.minimum(1, tt / 0.01) * np.exp(-tt * 4) + noise(len(tt), 80, 600) * np.exp(-tt * 10) * 0.6)

# Wind (2 s, seamless loop): rushing air; the game sets its volume from your speed.
tt = t(2.0)
save("wind", noise(len(tt), 150, 2500) * (1 + 0.3 * np.sin(2 * np.pi * 1.5 * tt)) + noise(len(tt), 3000, 7000) * 0.2)
