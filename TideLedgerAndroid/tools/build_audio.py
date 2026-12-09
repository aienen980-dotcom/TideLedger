#!/usr/bin/env python3
"""Generate the richer combat/ambience sample set from the shipped base WAVs.

The original recordings stay untouched; every new file is a layered/variant
render at 24 kHz mono 16-bit so SoundPool can stream it on the phone.
Not part of the APK build; run from the project root when the set needs to change.
"""
from pathlib import Path
import wave
import numpy as np

RATE = 24000
AUDIO = Path(__file__).resolve().parents[1] / "assets" / "audio"
RNG = np.random.default_rng(20261206)


def read(name):
    with wave.open(str(AUDIO / f"{name}.wav"), "rb") as w:
        assert w.getframerate() == RATE and w.getnchannels() == 1
        raw = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float32) / 32768.0
    return raw


def write(name, x):
    x = np.asarray(x, dtype=np.float32)
    peak = float(np.max(np.abs(x))) or 1.0
    x = x / peak * 0.94
    pcm = np.clip(x * 32767.0, -32768, 32767).astype(np.int16)
    with wave.open(str(AUDIO / f"{name}.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(pcm.tobytes())


def pitch(x, factor):
    if abs(factor - 1.0) < 1e-4:
        return x.copy()
    n = max(1, int(len(x) / factor))
    pos = np.arange(n, dtype=np.float64) * factor
    return np.interp(pos, np.arange(len(x)), x).astype(np.float32)


def lowpass(x, cutoff):
    alpha = 1.0 - np.exp(-2 * np.pi * cutoff / RATE)
    y = np.empty_like(x); acc = 0.0
    for i, v in enumerate(x):
        acc += alpha * (v - acc); y[i] = acc
    return y


def highpass(x, cutoff):
    return x - lowpass(x, cutoff)


def reverb(x, seconds=.28, mix=.28, decay=9.0):
    n = max(8, int(seconds * RATE))
    t = np.arange(n) / RATE
    imp = RNG.normal(0, 1, n).astype(np.float32) * np.exp(-t * decay)
    imp[0] = 1.0
    size = 1
    while size < len(x) + n:
        size *= 2
    wet = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(imp, size))[:len(x)]
    return (x * (1 - mix) + wet * mix).astype(np.float32)


def env(x, attack=.002, release=.03):
    x = x.copy()
    a = max(1, int(attack * RATE)); r = max(1, int(release * RATE))
    a = min(a, len(x)); r = min(r, len(x))
    x[:a] *= np.linspace(0, 1, a, dtype=np.float32)
    x[-r:] *= np.linspace(1, 0, r, dtype=np.float32)
    return x


def fit(x, n):
    n = int(n)
    if len(x) >= n:
        return x[:n]
    return np.concatenate([x, np.zeros(n - len(x), np.float32)])


def pad(x, seconds):
    want = int(seconds * RATE)
    if len(x) >= want:
        return x[:want]
    return np.concatenate([x, np.zeros(want - len(x), np.float32)])


def noise(seconds, color=1.0):
    n = max(1, int(seconds * RATE))
    x = RNG.normal(0, 1, n).astype(np.float32)
    if color != 1.0:
        x = lowpass(x, 1200) * color
    return x


def tone(freq, seconds, decay):
    t = np.arange(int(seconds * RATE)) / RATE
    return np.sin(2 * np.pi * freq * t) * np.exp(-t * decay)


def click(duration=.09, body=1800, air=4200):
    t = np.arange(int(duration * RATE)) / RATE
    return (noise(duration) * np.exp(-t * 60) * .8 +
            np.sin(2 * np.pi * body * t) * np.exp(-t * 34) * .35 +
            np.sin(2 * np.pi * air * t) * np.exp(-t * 22) * .16)


def main():
    shot = read("Shot"); soft = read("ShotSoft"); room = read("ShotRoom"); far = read("ShotFar")
    click0 = read("Click"); slide = read("Slide"); foley = read("Foley")
    foot = read("Foot"); metal = read("FootMetal"); hit = read("Hit")

    # Close gunshot variants: real transient + slight pitch/EQ/reverb changes.
    write("Shot1", env(shot, .001, .08))
    write("Shot2", env(reverb(lowpass(pitch(shot, .94), 6200), .18, .18), .001, .10))
    write("Shot3", env(highpass(pitch(shot, 1.045), 110), .001, .08))
    write("ShotSoft1", env(lowpass(pitch(soft, .96), 3800), .001, .12))
    write("ShotSoft2", env(reverb(lowpass(pitch(soft, 1.03), 4600), .12, .20), .001, .12))
    write("ShotRoom1", env(reverb(pitch(room, .97), .36, .34), .001, .12))
    write("ShotRoom2", env(reverb(pitch(room, 1.04), .42, .30), .001, .12))
    for i, factor in enumerate((.90, 1.0, 1.08)):
        write(f"ShotFar{i+1}", env(reverb(lowpass(pitch(far, factor), 2600 + i * 500), .55, .40), .004, .16))
    write("ShotTail", env(reverb(lowpass(far, 1600), .65, .62), .01, .30))
    write("ShotTailRoom", env(reverb(lowpass(room, 2200), .55, .55), .01, .30))

    # Mechanical layers.
    write("Shell1", env(click(.13, 3200, 5100), .0005, .04))
    write("Shell2", env(click(.11, 2700, 4400), .0005, .04))
    write("Bolt1", env(np.concatenate([click(.07, 1600, 3600), np.zeros(int(.045*RATE), np.float32),
                                       click(.06, 1200, 2800)]), .0005, .03))
    write("Bolt2", env(np.concatenate([click(.06, 2100, 4300), np.zeros(int(.055*RATE), np.float32),
                                       click(.055, 1500, 3200)]), .0005, .03))
    write("MagOut", env(np.concatenate([click(.10, 900, 2400), noise(.06) * .12]), .001, .04))
    write("MagIn", env(np.concatenate([click(.09, 700, 1900), np.zeros(int(.05*RATE), np.float32),
                                       click(.09, 1100, 2700)]), .001, .05))
    write("BoltRelease", env(lowpass(slide, 5000), .001, .05))

    # Footsteps: concrete/gravel/metal/mud + cloth.
    for i, factor in enumerate((.94, 1.06)):
        write(f"FootConcrete{i+1}", env(lowpass(pitch(foot, factor), 4200), .001, .04))
        write(f"FootMetal{i+1}", env(reverb(highpass(pitch(metal, factor), 350), .12, .18), .001, .05))
        base = pitch(foot, factor)
        grit = noise(len(base) / RATE)[:len(base)] * np.exp(-np.arange(len(base))/RATE*28) * .55
        gravel = grit + base * .55
        write(f"FootGravel{i+1}", env(lowpass(gravel, 5200), .001, .035))
        mud = lowpass(base, 900) * .75 + grit * .30
        write(f"FootMud{i+1}", env(mud, .002, .04))
        write(f"Cloth{i+1}", env(highpass(pitch(foley, factor + .05), 1800) * .55, .002, .06))

    # Impacts and feedback.
    n = len(hit)
    flesh = lowpass(hit, 1800) * .8 + fit(tone(90, .16, 22), n) * .45 + fit(noise(.10), n) * np.exp(-np.arange(n)/RATE*45) * .2
    write("ImpactFlesh", env(flesh, .001, .03))
    armor = click(.14, 2100, 3900) * .9 + fit(tone(2600, .18, 16), int(.14*RATE)) * .28
    write("ImpactArmor", env(armor, .001, .04))
    concrete = lowpass(hit, 900) * .9 + fit(noise(.08), n) * .16
    write("ImpactConcrete", env(concrete, .001, .03))
    ring = click(.15, 2700, 4700) * .75 + fit(tone(3400, .22, 13), int(.15*RATE)) * .3
    write("ImpactMetal", env(ring, .001, .05))
    write("Hitmarker", env(highpass(click(.05, 2400, 5200), 1800), .0005, .02))
    write("KillConfirm", env(np.concatenate([tone(620, .09, 24) * .35, tone(930, .12, 18) * .3]), .001, .03))

    # Indoor room tone loop (seamless enough for a bed under the close mix).
    seconds = 4.0; n = int(seconds * RATE)
    t = np.arange(n) / RATE
    hum = (np.sin(2*np.pi*50*t) * .045 + np.sin(2*np.pi*100*t) * .022 +
           lowpass(RNG.normal(0, 1, n).astype(np.float32), 220) * .18)
    hum *= .65 + .12*np.sin(2*np.pi*.13*t)
    write("RoomTone", hum)


if __name__ == "__main__":
    main()
