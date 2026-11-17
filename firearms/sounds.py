"""Generates the weapon sounds. Run: python3 sounds.py (needs numpy and ffmpeg)."""
import subprocess, tempfile, wave
import numpy as np

SR = 44100
rng = np.random.default_rng(21)
OUT = "src/main/resources/assets/firearms/sounds/"


def t(sec): return np.arange(int(SR * sec)) / SR


def noise(n, lo, hi):
    spec = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / SR)
    spec[(f < lo) | (f > hi)] = 0
    x = np.fft.irfft(spec, n)
    return x / np.abs(x).max()


def save(name, x):
    x = x / np.abs(x).max() * 0.95
    with tempfile.NamedTemporaryFile(suffix=".wav") as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
            w.writeframes((x * 32767).astype(np.int16).tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", "6", OUT + name + ".ogg"], check=True)


def shot(sec, boom_lo, boom_hi, boom_decay, crack_amp, tail):
    """Supersonic crack, muzzle blast, then the room/terrain echo tail."""
    tt = t(sec)
    crack = noise(len(tt), 1500, 14000) * np.exp(-tt * 900) * crack_amp
    blast = noise(len(tt), boom_lo, boom_hi) * np.exp(-tt * boom_decay)
    body = noise(len(tt), 300, 3000) * np.exp(-tt * 35) * 0.6
    echo = noise(len(tt), 120, 2500) * np.exp(-tt * 4) * tail * np.minimum(1, tt / 0.04)
    return (crack + blast + body + echo) * np.minimum(1, tt / 0.0008)


def click(tt, at, freqs=(2900, 4700, 7100), decay=180, amp=1.0, thump=0.0):
    """Metal parts snapping together at time `at`: short inharmonic ring plus a transient."""
    d = np.clip(tt - at, 0, None) * (tt >= at)
    ring = sum(np.sin(2 * np.pi * f * d) for f in freqs) * np.exp(-d * decay)
    hit = noise(len(tt), 1000, 12000) * np.exp(-d * 900) * (tt >= at)
    low = np.sin(2 * np.pi * 140 * d) * np.exp(-d * 40) * thump * (tt >= at)
    return (ring * 0.4 + hit + low) * amp


def scrape(tt, at, dur, lo=1500, hi=6000, amp=0.4):
    """Metal sliding over metal (magazine out, slide pulled)."""
    w = ((tt >= at) & (tt < at + dur)) * np.sin(np.pi * np.clip((tt - at) / dur, 0, 1))
    return noise(len(tt), lo, hi) * w * amp


save("pistol_shot", shot(1.4, 40, 500, 7, 1.2, 0.35))
save("rifle_shot", shot(1.1, 60, 900, 10, 1.6, 0.3))
tt = t(0.2); save("dry_fire", click(tt, 0.01, (3300, 5200), 260))

tt = t(2.2)  # pistol: mag release, mag out, new mag seated, slide racked and released
save("pistol_reload", click(tt, 0.30, amp=0.6) + scrape(tt, 0.34, 0.14) + click(tt, 1.10, amp=1.0, thump=1.2)
     + scrape(tt, 1.60, 0.16, 2000, 7000, 0.5) + click(tt, 1.84, (2400, 3900, 6100), 120, 1.2, 0.8))
tt = t(2.5)  # rifle: paddle release, mag rocked out, new mag rocked in, bolt pulled and slammed home
save("rifle_reload", click(tt, 0.32, amp=0.6) + scrape(tt, 0.38, 0.2, 900, 4000) + click(tt, 1.25, (1900, 3100), 140, 1.0, 1.4)
     + click(tt, 1.33, amp=0.5) + scrape(tt, 1.86, 0.15, 1200, 5000, 0.5) + click(tt, 2.08, (1700, 2900, 5200), 90, 1.3, 1.0))
tt = t(0.8)  # knife flipped open: handles rattle, latch clicks shut
save("knife_flip", sum(click(tt, a, (5200, 7900), 300, 0.5) for a in (0.08, 0.22, 0.36, 0.5)) + click(tt, 0.66, (3600, 6100), 200, 1.0))
tt = t(2.4)
save("knife_inspect", sum(click(tt, a, (5200, 7900), 300, 0.45) for a in np.arange(0.1, 2.0, 0.16)) + click(tt, 2.1, (3600, 6100), 200, 1.0))
