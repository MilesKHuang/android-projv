# Synthesizes the 32 s soundtrack for the proJV demo video (120 BPM, minor-key
# electronic, no samples). Output: music.wav (44.1 kHz stereo 16-bit).
import math
import os
import random
import struct
import wave

SR = 44100
DUR = 32.0
N = int(SR * DUR)
L = [0.0] * N
R = [0.0] * N

random.seed(7)


def add(i, v, pan=0.0):
    if 0 <= i < N:
        L[i] += v * (1.0 - max(0.0, pan))
        R[i] += v * (1.0 + min(0.0, pan))


def hz(m):
    return 440.0 * 2 ** ((m - 69) / 12.0)


# ---- chords (MIDI notes), one per section; crossfade at boundaries ----------
CHORDS = [
    (0.0, 8.0, [45, 57, 60, 64, 69]),      # A2 E3 C4 E4 A4  (Am)
    (8.0, 16.0, [41, 53, 57, 60, 64]),     # F2 F3 A3 C4 E4  (Fmaj7)
    (16.0, 24.0, [48, 55, 60, 64, 67]),    # C3 G3 C4 E4 G4  (C)
    (24.0, 27.5, [43, 50, 55, 59, 62]),    # G2 D3 G3 B3 D4  (G)
    (27.5, 32.0, [45, 57, 60, 64, 69]),    # Am again
]

TWO_PI = 2 * math.pi

# ---- pad: detuned sine clusters with slow tremolo ---------------------------
XF = 0.6
for start, end, notes in CHORDS:
    a = int((start - XF / 2) * SR)
    b = int((end + XF / 2) * SR)
    if a < 0:
        a = 0
    if b > N:
        b = N
    for n in notes:
        f = hz(n)
        for det, wt in ((0.9975, 0.5), (1.0025, 0.5)):
            w = TWO_PI * f * det / SR
            ph = (n * 0.37) % TWO_PI
            for i in range(a, b):
                t = i / SR
                # fade in/out at the section boundary over XF seconds
                g = min(1.0, (t - (start - XF / 2)) / XF) * min(1.0, ((end + XF / 2) - t) / XF)
                if g <= 0:
                    continue
                trem = 0.82 + 0.18 * math.sin(TWO_PI * 0.13 * t + n)
                v = 0.055 * wt * g * trem * math.sin(w * i + ph)
                add(i, v, pan=(n - 60) / 60.0)

# intro / outro gain on the whole pad (in-place via a second pass is messy; the
# section gains already fade; add a global fade at both ends here)
for i in range(N):
    t = i / SR
    g = 1.0
    if t < 2.2:
        g = t / 2.2
    if t > 29.4:
        g = max(0.0, 1.0 - (t - 29.4) / 2.6)
    L[i] *= g
    R[i] *= g

# ---- pulse: eighth-note plucks from 3 s to 27.5 s ---------------------------
STEP = 0.25
t = 3.0
k = 0
while t < 27.4:
    # pick a chord for this time
    notes = CHORDS[0][2]
    for s, e, c in CHORDS:
        if s <= t < e:
            notes = c
            break
    # pattern over 8 eighth notes: 0,1,2,0,1,2,0,1 (index into upper chord tones)
    idx = [2, 3, 4, 3, 2, 4, 3, 2][k % 8]
    f = hz(notes[idx] + 12)  # one octave up: plucky
    accent = 1.0 if k % 4 == 0 else 0.62
    amp = 0.085 * accent
    tau = 0.075
    pan = -0.35 if k % 2 == 0 else 0.35
    i0 = int(t * SR)
    n_samp = int(0.45 * SR)
    for j in range(n_samp):
        env = math.exp(-j / (tau * SR)) * (1 - math.exp(-j / 90.0))
        v = amp * env * math.sin(TWO_PI * f * j / SR)
        add(i0 + j, v, pan)
    t += STEP
    k += 1

# ---- kick / thump at transitions --------------------------------------------
for bt in (0.05, 3.0, 8.0, 13.0, 18.5, 23.0, 27.5, 31.2):
    i0 = int(bt * SR)
    n_samp = int(0.5 * SR)
    for j in range(n_samp):
        tt = j / SR
        f = 40.0 + 70.0 * math.exp(-tt / 0.045)
        env = math.exp(-tt / 0.16)
        v = 0.5 * env * math.sin(TWO_PI * f * tt)
        add(i0 + j, v, 0.0)

# ---- whoosh at transitions (band-limited noise, 0.5 s) ----------------------
for bt in (3.0, 8.0, 13.0, 18.5, 23.0, 27.5):
    start = int((bt - 0.28) * SR)
    n_samp = int(0.55 * SR)
    # crude 2-pole low/high blend: moving average + difference
    prev = 0.0
    lp = 0.0
    for j in range(n_samp):
        x = random.uniform(-1, 1)
        lp = lp + 0.35 * (x - lp)          # low-pass
        hp = x - lp                         # high-pass
        band = 0.65 * hp + 0.35 * lp
        env = math.sin(math.pi * j / n_samp) ** 2
        v = 0.16 * env * band
        add(start + j, v, pan=0.25 * math.sin(TWO_PI * j / n_samp))

# ---- master: soft clip + normalise ------------------------------------------
peak = 0.0
for i in range(N):
    L[i] = math.tanh(L[i] * 1.15)
    R[i] = math.tanh(R[i] * 1.15)
    peak = max(peak, abs(L[i]), abs(R[i]))
g = 0.86 / peak if peak > 0 else 1.0
frames = bytearray()
for i in range(N):
    l = int(max(-1.0, min(1.0, L[i] * g)) * 32767)
    r = int(max(-1.0, min(1.0, R[i] * g)) * 32767)
    frames += struct.pack("<hh", l, r)

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "music.wav")
w = wave.open(out, "wb")
w.setnchannels(2)
w.setsampwidth(2)
w.setframerate(SR)
w.writeframes(bytes(frames))
w.close()
print("wrote", out, N, "samples", round(N / SR, 2), "s")
