"""Draws the Granite logo: an isometric block of pink granite.

Each face is a 100x100 texture of mineral grains (feldspar, quartz, biotite)
mapped onto the cube with an affine transform, then shaded per face.
Usage: python3 block.py full|small > block.svg
"""
import math
import random
import sys

VARIANT = sys.argv[1] if len(sys.argv) > 1 else 'full'

# Cube corners in a 1024 box (true isometric, edge 400).
T, R, C, L = (512, 112), (858, 312), (512, 512), (166, 312)
B, RR, LL = (512, 912), (858, 712), (166, 712)

BASE = '#b88676'          # pink granite ground
GRAINS = [                 # colour, share, size factor
    ('#d29a83', 0.30, 1.25),  # pink feldspar
    ('#e7ded8', 0.20, 0.95),  # quartz
    ('#9a5a49', 0.22, 1.05),  # deep feldspar
    ('#2a2325', 0.20, 0.70),  # biotite
    ('#7f7471', 0.08, 0.90),  # grey quartz
]


def grain(rng, cx, cy, size):
    n = rng.randint(5, 7)
    rot = rng.random() * math.tau
    stretch = 0.6 + rng.random() * 0.6
    pts = []
    for i in range(n):
        a = rot + i * math.tau / n + rng.uniform(-0.25, 0.25)
        r = size * rng.uniform(0.65, 1.0)
        x = math.cos(a) * r
        y = math.sin(a) * r * stretch
        ca, sa = math.cos(rot), math.sin(rot)
        pts.append((cx + x * ca - y * sa, cy + x * sa + y * ca))
    return ' '.join(f'{x:.2f},{y:.2f}' for x, y in pts)


def texture(seed):
    rng = random.Random(seed)
    if VARIANT == 'small':
        count, scale = 44, 4.2
    else:
        count, scale = 900, 2.3
    out = [f'<rect x="-2" y="-2" width="104" height="104" fill="{BASE}"/>']
    for _ in range(count):
        roll = rng.random()
        acc = 0
        for colour, share, size in GRAINS:
            acc += share
            if roll <= acc:
                break
        s = scale * size * rng.uniform(0.6, 1.5)
        x, y = rng.uniform(-3, 103), rng.uniform(-3, 103)
        out.append(f'<polygon points="{grain(rng, x, y, s)}" fill="{colour}"/>')
    return '\n'.join(out)


def matrix(origin, u, v):
    # maps texture (0..100, 0..100) onto a face spanned by u and v from origin
    return f'matrix({u[0]/100:.4f} {u[1]/100:.4f} {v[0]/100:.4f} {v[1]/100:.4f} {origin[0]} {origin[1]})'


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1])


def poly(*pts):
    return ' '.join(f'{x},{y}' for x, y in pts)


faces = [
    # name, clip polygon, origin, u, v, shade overlay
    ('top', poly(T, R, C, L), L, sub(T, L), sub(C, L), ('#ffffff', 0.12)),
    ('left', poly(L, C, B, LL), L, sub(C, L), sub(LL, L), ('#000000', 0.12)),
    ('right', poly(C, R, RR, B), C, sub(R, C), sub(B, C), ('#000000', 0.36)),
]

svg = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" width="1024" height="1024">',
       '<title>Granite</title>', '<defs>']
for name, clip, *_ in faces:
    svg.append(f'<clipPath id="f-{name}"><polygon points="{clip}"/></clipPath>')
svg.append('</defs>')

edge = 13 if VARIANT == 'full' else 34
# dark outline under everything, so the block reads on light and dark backgrounds
svg.append(f'<polygon points="{poly(T, R, RR, B, LL, L)}" fill="#2a2325" stroke="#2a2325" '
           f'stroke-width="{edge * 2}" stroke-linejoin="round"/>')
for i, (name, clip, origin, u, v, (shade, alpha)) in enumerate(faces):
    svg.append(f'<g clip-path="url(#f-{name})">')
    svg.append(f'<g transform="{matrix(origin, u, v)}">{texture(11 + i * 97)}</g>')
    svg.append(f'<polygon points="{clip}" fill="{shade}" fill-opacity="{alpha}"/>')
    svg.append('</g>')
# light catches the two front top edges
hl = 10 if VARIANT == 'full' else 22
svg.append(f'<polyline points="{poly(L, C, R)}" fill="none" stroke="#f3e6df" stroke-opacity=".55" '
           f'stroke-width="{hl}" stroke-linejoin="round" stroke-linecap="round"/>')
svg.append(f'<line x1="{C[0]}" y1="{C[1]}" x2="{B[0]}" y2="{B[1]}" stroke="#2a2325" stroke-opacity=".35" stroke-width="{hl * .8}"/>')
svg.append('</svg>')
print('\n'.join(svg))
