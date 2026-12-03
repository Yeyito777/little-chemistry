#!/usr/bin/env python3
"""Composes "Orbit", the ambient piece that plays during Little Chemistry's ending, and encodes it to Ogg Vorbis.

Everything is synthesized here: slow detuned pads through a D-Lydian progression, a low drone, and a sparse bell
arpeggio, all in a long convolution reverb. Deterministic (fixed seed), so the same file comes out every time.

Usage: python3 tools/space_music.py src/main/resources/assets/little_chemistry/sounds/music/space.ogg
Needs numpy, scipy, and ffmpeg with libvorbis.
"""
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np
from scipy.signal import fftconvolve

RATE = 44100
LENGTH = 112.0
rng = np.random.default_rng(1_000_000)


def note(name):
    names = {"C": 0, "C#": 1, "D": 2, "D#": 3, "E": 4, "F": 5, "F#": 6, "G": 7, "G#": 8, "A": 9, "A#": 10, "B": 11}
    pitch, octave = name[:-1], int(name[-1])
    midi = 12 * (octave + 1) + names[pitch]
    return 440.0 * 2 ** ((midi - 69) / 12)


# (start seconds, length seconds, pad notes, arpeggio notes)
PROGRESSION = [
    (0, 14, ["D3", "A3", "E4", "F#4"], ["A5", "E5", "F#5", "D6"]),
    (13, 12, ["B2", "F#3", "D4", "A4"], ["F#5", "D5", "A5", "C#6"]),
    (24, 12, ["G2", "D3", "B3", "C#4", "F#4"], ["D6", "B5", "F#5", "C#6"]),
    (35, 12, ["E3", "B3", "D4", "F#4", "G#4"], ["B5", "G#5", "E6", "F#5"]),
    (46, 12, ["D3", "A3", "C#4", "E4", "F#4"], ["E6", "C#6", "A5", "F#6"]),
    (57, 12, ["B2", "F#3", "A3", "D4", "E4"], ["D6", "A5", "E6", "B5"]),
    (68, 12, ["G2", "D3", "A3", "B3", "F#4"], ["F#6", "D6", "B5", "A6"]),
    (79, 12, ["A2", "E3", "C#4", "E4", "B4"], ["E6", "C#6", "B5", "G#5"]),
    (90, 22, ["D2", "A2", "E3", "F#3", "A3", "E4"], ["A5", "F#5", "E5", "D6"]),
]


def envelope(n, attack, release):
    t = np.arange(n) / RATE
    env = np.ones(n)
    a = t < attack
    env[a] = 0.5 - 0.5 * np.cos(np.pi * t[a] / attack)
    r = t > (n / RATE - release)
    env[r] *= 0.5 + 0.5 * np.cos(np.pi * (t[r] - (n / RATE - release)) / release)
    return env


def pad(out, start, length, notes):
    begin = int(start * RATE)
    n = int(length * RATE)
    t = np.arange(n) / RATE
    env = envelope(n, 4.5, 5.0)
    for i, name in enumerate(notes):
        f = note(name)
        level = 0.07 / (1 + 0.15 * i)
        for channel in range(2):
            voice = np.zeros(n)
            for detune in (-0.0035, 0.0, 0.004):
                phase = rng.uniform(0, 2 * np.pi)
                ff = f * (1 + detune + (0.0012 if channel else -0.0012))
                # Slow, shallow pitch drift (about two cents) for a chorus-like shimmer.
                arg = 2 * np.pi * ff * t + phase + (ff * 0.0008 / 0.17) * np.sin(2 * np.pi * 0.17 * t + phase)
                voice += np.sin(arg) + 0.18 * np.sin(2 * arg + 0.3) + 0.06 * np.sin(3 * arg + 1.1)
            swell = 0.75 + 0.25 * np.sin(2 * np.pi * (0.05 + 0.02 * i) * t + i)
            out[channel, begin:begin + n] += voice * env * swell * level


def bell(out, at, f, level, pan):
    n = int(6.0 * RATE)
    begin = int(at * RATE)
    if begin + n > out.shape[1]:
        n = out.shape[1] - begin
    if n <= 0:
        return
    t = np.arange(n) / RATE
    attack = np.minimum(t / 0.004, 1.0)
    tone = (np.sin(2 * np.pi * f * t) * np.exp(-t / 1.9)
            + 0.35 * np.sin(2 * np.pi * f * 2.0 * t) * np.exp(-t / 0.9)
            + 0.12 * np.sin(2 * np.pi * f * 2.76 * t) * np.exp(-t / 0.35))
    tone *= attack * level
    out[0, begin:begin + n] += tone * np.cos(pan * np.pi / 2)
    out[1, begin:begin + n] += tone * np.sin(pan * np.pi / 2)


def drone(out):
    n = out.shape[1]
    t = np.arange(n) / RATE
    env = envelope(n, 8.0, 14.0)
    for channel in range(2):
        f = note("D2") * (1 + (0.001 if channel else -0.001))
        out[channel] += 0.05 * np.sin(2 * np.pi * f * t) * env * (0.8 + 0.2 * np.sin(2 * np.pi * 0.031 * t))
        out[channel] += 0.025 * np.sin(2 * np.pi * f * 1.5 * t + 0.5) * env


def arpeggios(out):
    for start, length, _, arp in PROGRESSION:
        if start < 10:
            continue
        density = 1.5 if start < 30 else 0.95 if start < 85 else 1.6
        at = start + 0.6
        i = 0
        while at < start + length - 1.0 and at < LENGTH - 9.0:
            f = note(arp[i % len(arp)])
            level = 0.045 * (0.75 + 0.25 * rng.random())
            pan = 0.2 + 0.6 * ((i * 0.37) % 1.0)
            bell(out, at + rng.uniform(-0.04, 0.04), f, level, pan)
            at += density * (1.0 + 0.5 * (i % 3 == 2))
            i += 1


def reverb(dry):
    n = int(5.5 * RATE)
    t = np.arange(n) / RATE
    wet = np.zeros_like(dry)
    for channel in range(2):
        impulse = rng.standard_normal(n) * np.exp(-t / 1.8)
        # Darken the tail: a gentle one-pole low-pass in the frequency domain.
        spectrum = np.fft.rfft(impulse)
        freqs = np.fft.rfftfreq(n, 1 / RATE)
        spectrum /= np.sqrt(1 + (freqs / 3500.0) ** 2)
        impulse = np.fft.irfft(spectrum, n)
        impulse /= np.sqrt(np.sum(impulse ** 2))
        wet[channel] = fftconvolve(dry[channel], impulse)[: dry.shape[1]]
    return 0.55 * dry + 0.9 * wet


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    out = np.zeros((2, int(LENGTH * RATE)))
    drone(out)
    for start, length, notes, _ in PROGRESSION:
        pad(out, start, min(length + 1.5, LENGTH - start), notes)
    arpeggios(out)
    mix = reverb(out)
    mix *= envelope(mix.shape[1], 3.0, 9.0)
    mix /= np.max(np.abs(mix)) / 0.56  # about -19 LUFS, near vanilla music
    pcm = (np.clip(mix.T, -1, 1) * 32767).astype("<i2")
    target = sys.argv[1]
    os.makedirs(os.path.dirname(os.path.abspath(target)), exist_ok=True)
    with tempfile.TemporaryDirectory() as scratch:
        wav_path = os.path.join(scratch, "space.wav")
        with wave.open(wav_path, "wb") as wav:
            wav.setnchannels(2)
            wav.setsampwidth(2)
            wav.setframerate(RATE)
            wav.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav_path, "-c:a", "libvorbis", "-q:a", "1.5",
                        "-map_metadata", "-1", target], check=True)
    print(f"wrote {target} ({os.path.getsize(target) / 1e6:.2f} MB, {LENGTH:.0f} s)")


if __name__ == "__main__":
    main()
