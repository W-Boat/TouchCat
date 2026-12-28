"""Generate TouchCat's original non-musical effects with just the Python standard library.

Run `python tools/cat_sounds.py` to render or add `--check` to verify the committed WAVs.
All excitation comes from generated pressure pulses, glottal cycles and seeded noise.
"""

import argparse
import io
import math
from pathlib import Path
from random import Random
import struct
import wave


RATE = 24000
RAW = Path(__file__).resolve().parents[1] / 'app/src/main/res/raw'


def band(width):
    """Damped resonator, with zeros at DC and Nyquist. Width and centre are in Hz."""
    radius = math.exp(-math.pi * width / RATE)
    x1 = x2 = y1 = y2 = 0.0

    def filter_sample(x, centre):
        nonlocal x1, x2, y1, y2
        c = 2 * radius * math.cos(math.tau * centre / RATE)
        y = (1 - radius) * (x - x2) + c * y1 - radius * radius * y2
        x1, x2, y1, y2 = x, x1, y, y1
        return y

    return filter_sample


def curve(t, *points):
    """Smoothly interpolate a contour. Time is in milliseconds throughout."""
    start, a = points[0]
    for stop, b in points[1:]:
        if t <= stop:
            u = max(0.0, (t - start) / (stop - start))
            return a + (b - a) * u * u * (3 - 2 * u)
        start, a = stop, b
    return a


def impact(t, decay):
    if t <= 0:
        return 0.0
    return (1 - math.exp(-t / 0.8)) * math.exp(-t / decay)


def contact(kind, times, noise):
    # A soft pad, fur brushing the floor, or a wound ball skipping to a stop.
    if kind == 'paw':
        contacts = [(2, 1), (9, .42), (17, .20)]
        centre, decay = 270, 21
    elif kind == 'roll':
        contacts = [(7, .43), (66, .62), (135, .47), (216, .82)]
        centre, decay = 178, 30
    else:
        contacts = [(3, 1), (107, .6), (175, .32), (218, .13)]
        centre, decay = 368, 18
    pad, body, felt, fibres = band(105), band(275), band(910), band(1820)
    for t in times:
        bump = sum(weight * impact(t - start, decay) for start, weight in contacts)
        edge = sum(weight * impact(t - start, 5) for start, weight in contacts)
        rub = .05 * bump
        if kind == 'roll':
            rub += curve(t, (0, 0), (50, .075), (126, .032), (183, .089), (289, 0))
            bump *= 1.48
        grain = noise()
        yield (pad(grain * bump, centre + 85 * bump) + .52 * body(grain * bump, 610)
               + felt(grain * (.18 * edge + rub), 1360 + 430 * bump)
               + fibres(noise() * (.13 * edge + .5 * rub), 3200))


def call(kind, times, noise):
    # A single irregular vocal gesture. Opening and then rounding the mouth moves
    # the resonances independently of the glottal frequency.
    chirp = kind == 'chirp'
    if chirp:
        pitch = [(0, 405), (49, 598), (82, 553), (163, 915), (235, 743)]
        level = [(0, 0), (33, .61), (59, .25), (111, 1), (162, .85), (235, 0)]
        jaw = [(0, .05), (103, .65), (173, .4), (232, .03)]
    else:
        pitch = [(0, 361), (69, 439), (171, 631), (282, 578), (471, 397), (574, 302)]
        level = [(0, 0), (62, .44), (139, .85), (235, 1), (368, .72), (502, .39), (584, 0)]
        jaw = [(0, .04), (84, .16), (208, .78), (310, 1), (482, .2), (584, .01)]
    nasal, first, second, third = band(205), band(340), band(455), band(670)
    drift = band(61)
    phase = 0.0
    for t in times:
        opening = curve(t, *jaw)
        flutter = math.sin(.041 * t + .4 * math.sin(.023 * t))
        f0 = curve(t, *pitch) * (1 + .012 * flutter + .19 * drift(noise(), 38))
        phase = (phase + math.tau * f0 / RATE) % math.tau
        source = sum(math.sin(h * phase) / h ** 1.13 for h in range(1, 10))
        source += noise() * (.055 + .04 * opening)
        front = curve(t, (0, 1850), (91, 2850), (193, 2380), (451, 1410))
        voice = (.15 * source + .48 * (1 - opening) * nasal(source, 457)
                 + (.28 + opening) * first(source, 626 + 520 * opening)
                 + .91 * second(source, front) + .58 * third(source, 3710 + 235 * opening))
        trill = 1 + (.26 if chirp else .046) * math.sin(.184 * t + flutter)
        yield curve(t, *level) * trill * voice


def purr(times, noise):
    # Irregular 24–29 Hz closures, with a quieter transition between breaths.
    chest, throat, rasp = band(98), band(177), band(575)
    cycle = bias = 0.0
    strength = speed = 1.0
    for t in times:
        breath = curve(t, (0, 0), (141, .92), (396, .74), (482, .34), (631, 1), (941, 0))
        cycle += (26 + 1.55 * math.sin(t * .011)) * speed / RATE
        if cycle >= 1:
            cycle -= 1
            strength, speed = 1 + .16 * noise(), 1 + .045 * noise()
        glottis = strength * impact(38 * cycle, 2.1)
        air = (.105 + .53 * glottis) * noise()
        rumble = (.64 * chest(glottis + air, 178) + 1.37 * throat(air + glottis, 327)
                  + .48 * rasp(air, 673))
        # Keep the pulse audible above the bass cut-off of small phone speakers.
        pulse = breath * math.tanh(5 * rumble)
        bias += .01 * (pulse - bias)
        yield pulse - bias


def hiss(times, noise):
    airflow, sibilant, teeth = band(1280), band(1820), band(1970)
    for t in times:
        air = curve(t, (0, 0), (18, .94), (55, .77), (115, .84), (265, .41), (374, 0))
        pressure = air + .49 * impact(t - 6, 9)
        yield pressure * (airflow(noise(), 1550) + .82 * sibilant(noise(), 2890 + air * 1210)
                          + .3 * teeth(noise(), 6050))


# Each entry defines the timing of individual exhalations, then the source pitch,
# throat resonance, proportion of air noise and the impacts of a paw landing.
ANIMALS = {
    'puppy': ([(0, 164, 1.), (208, 116, .62)], 312, 973, .41, [(0, 1.), (20, .62)], 315),
    'pug': ([(0, 78, .6), (94, 238, 1.)], 178, 765, .80, [(0, 1.), (11, .65), (31, .38)], 255),
    'dachshund': ([(0, 215, 1.), (236, 85, .43)], 241, 1150, .44, [(0, 1.), (34, .52)], 374),
    'retriever': ([(0, 312, 1.)], 159, 634, .5, [(0, 1.), (14, .48)], 189),
    'rabbit': ([(0, 91, .94), (131, 76, .72)], 735, 1770, .23, [(0, .33), (46, 1.)], 228),
    'hamster': ([(0, 54, .7), (68, 81, 1.), (176, 49, .41)], 1237, 2381, .14, [(0, 1.), (19, .7), (52, .38)], 585),
    'fox': ([(0, 192, 1.), (253, 128, .7)], 580, 1411, .38, [(0, 1.), (22, .51)], 456),
    'bear': ([(0, 367, 1.)], 108, 429, .69, [(0, 1.), (31, .58), (60, .26)], 134),
}


def animal(kind, times, noise):
    steps = kind.endswith('_step')
    name = kind.removesuffix('_step')
    pulses, pitch, centre, roughness, impacts, weight = ANIMALS[name]
    chest, mouth, snout, breath = band(123), band(287), band(472), band(1530)
    if steps:
        for t in times:
            soft = sum(level * impact(t - delay, 27 if weight < 250 else 15) for delay, level in impacts)
            claw = sum(level * impact(t - delay, 4) for delay, level in impacts)
            grain = noise()
            yield (chest(soft * grain, weight + 65 * soft) + .59 * mouth(soft * grain, 320 + weight)
                   + .32 * snout(claw * grain, 1690 + weight) + .11 * breath(noise() * soft, 3100))
        return

    phase = drift = bias = 0.
    for t in times:
        level = jaw = 0.
        for start, length, pressure in pulses:
            u = (t - start) / length
            if 0 <= u < 1:
                jaw = curve(u, (0, .06), (.21, 1), (.51, .72), (1, .03))
                level = pressure * curve(u, (0, 0), (.12, .82), (.27, 1), (.6, .53), (1, 0))
                break
        drift += .037 * (noise() - drift)
        rise = .75 + .58 * jaw + .05 * math.sin(.086 * t) + roughness * drift
        phase = (phase + math.tau * pitch * rise / RATE) % math.tau
        voice = sum(math.sin(h * phase) / h ** 1.07 for h in range(1, 7))
        air = noise() * (.37 + jaw) * roughness
        source = voice * (1 + roughness * .43 * math.sin(.19 * t)) + air
        tone = (.21 * voice + .62 * chest(source, 1.33 * pitch) + 1.28 * mouth(source, centre * (.7 + .43 * jaw))
                + .66 * snout(source, centre * 1.73 + 391 * jaw) + .79 * breath(air, 2520 + 718 * jaw))
        sample = level * math.tanh(tone)
        # Remove the DC offset introduced by asymmetric glottal pressure and saturation.
        bias += .018 * (sample - bias)
        yield sample - bias


def render(kind, ms, target_db):
    rng = Random('touchcat:' + kind)
    times = [1000 * i / RATE for i in range(ms * RATE // 1000)]

    def noise():
        return 2 * rng.random() - 1

    if kind in ('paw', 'roll', 'yarn'):
        signal = contact(kind, times, noise)
    elif kind in ('meow', 'chirp'):
        signal = call(kind, times, noise)
    elif kind == 'purr':
        signal = purr(times, noise)
    elif kind == 'hiss':
        signal = hiss(times, noise)
    else:
        signal = animal(kind, times, noise)

    # Set loudness first, then preserve headroom even for sharp transients.
    samples = [x * curve(t, (0, 0), (2, 1), (ms - 14, 1), (ms - 1, 0))
               for t, x in zip(times, signal, strict=True)]
    rms = math.sqrt(sum(x * x for x in samples) / len(samples))
    gain = min(10 ** (target_db / 20) / rms, .45 / max(map(abs, samples)))
    pcm = [round(x * gain * 32767) for x in samples]
    peak = max(map(abs, pcm)) / 32768
    mean = sum(pcm) / len(pcm) / 32768
    db = 10 * math.log10(sum(x * x for x in pcm) / len(pcm) / 32768 ** 2)
    if pcm[0] or pcm[-1] or abs(mean) > .001 or peak > .451 or not -34 < db < -18:
        raise ValueError(f'Invalid waveform for {kind}: {peak=}, {mean=}, {db=}')
    print(f'{kind:6} {ms:3} ms  peak {peak:.3f}  RMS {db:5.1f} dBFS  DC {mean:+.6f}')
    out = io.BytesIO()
    with wave.open(out, 'wb') as wav:
        wav.setparams((1, 2, RATE, len(pcm), 'NONE', ''))
        wav.writeframes(struct.pack(f'<{len(pcm)}h', *pcm))
    return out.getvalue()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='compare generated WAVs without writing')
    args = parser.parse_args()
    if not args.check:
        RAW.mkdir(parents=True, exist_ok=True)
    effects = [('paw', 121, -23), ('roll', 306, -26), ('yarn', 270, -24),
               ('meow', 590, -23), ('purr', 952, -21), ('hiss', 379, -29), ('chirp', 241, -25)]
    for name, (pulses, *_) in ANIMALS.items():
        duration = max(start + length for start, length, _ in pulses) + 6
        effects += [(name, duration, -27 if name in ('hamster', 'rabbit') else -24), (name + '_step', 155, -27)]
    for name, duration, dbfs in effects:
        path = RAW / f'cat_{name}.wav'
        data = render(name, duration, dbfs)
        if args.check:
            if not path.exists() or path.read_bytes() != data:
                raise SystemExit(f'Regenerate {path.name} with python tools/cat_sounds.py')
        elif not path.exists() or path.read_bytes() != data:
            path.write_bytes(data)
