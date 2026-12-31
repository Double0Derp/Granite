#!/usr/bin/env python3
"""Draws docs/img/slab.webp: a seamless tile of polished pink granite, the top of the home page."""
import os, numpy as np
from PIL import Image
from scipy.spatial import cKDTree
S, SS, rng = 1024, 2, np.random.default_rng(7)
# feldspar, quartz and biotite, kept close together so that type can sit on top
feld = [(222, 164, 143), (214, 152, 131), (229, 176, 157), (205, 141, 120), (218, 158, 137)]
quartz, biotite, grey = (238, 214, 203), (120, 84, 76), (196, 160, 148)
n = 5200
pts = rng.random((n, 2)) * S
kind = rng.random(n)
col = np.array([quartz if k > .93 else biotite if k > .895 else grey if k > .84 else feld[int(k * 97) % 5] for k in kind], float)
y, x = np.mgrid[0:S * SS, 0:S * SS] / SS
wob = lambda a, b, f, p: 2.2 * np.sin(2 * np.pi * (f * a + p * b) / S)      # whole periods, so the edges still meet
q = np.stack([(x + wob(y, x, 23, 5)) % S, (y + wob(x, y, 19, 7)) % S], -1).reshape(-1, 2)
_, i = cKDTree(pts, boxsize=S).query(q, workers=-1)
img = Image.fromarray(col[i].reshape(S * SS, S * SS, 3).astype('uint8')).resize((S, S), Image.LANCZOS)
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'docs', 'img', 'slab.webp')
img.save(out, quality=52, method=6); print(os.path.getsize(out) // 1024, 'KB')
