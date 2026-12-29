#!/usr/bin/env python3
"""Builds Phosphor Legacy for Ornithe's names (Granite's 1.12 jars use them). The source is unchanged except for
fabric.mod.json and two client-only spots in LightingEngine; the client mixin is left out. Needs JAVA_HOME, and old/build/1.12.2/named.jar's inputs:

  python3 ../../old/build.py --named 1.12.2 && python3 build.py
"""
import os, re, subprocess, sys, zipfile, shutil
HERE = os.path.dirname(os.path.abspath(__file__)); OLD = os.path.join(HERE, '..', '..', 'old')
sys.argv = ['build.py']; src = open(OLD + '/build.py').read().split('\na = [x for x')[0]
g = {'__file__': OLD + '/build.py', '__name__': 'oldbuild'}; exec(compile(src, 'old/build.py', 'exec'), g)
V, VERSION = '1.12.2', '0.1.5+granite.1'; W = os.path.join(HERE, 'build'); shutil.rmtree(W, ignore_errors=True); os.makedirs(W + '/classes')
YARN = '1.12.2+build.576'

legacy = zipfile.ZipFile(g['fetch'](f'https://maven.legacyfabric.net/net/legacyfabric/yarn/{YARN}/yarn-{YARN}-mergedv2.jar')).read('mappings/mappings.tiny').decode()
ornithe = g['feather'](V).decode()


def read(text, to):
    """{official class: (name, {(kind, desc, name): new name})}"""
    out, cur, i = {}, None, text.split('\n', 1)[0].split('\t')[3:].index(to)
    for line in text.split('\n')[1:]:
        p = line.split('\t')
        if p[0] == 'c': cur = out[p[1]] = (p[1 + i] or p[1], {})
        elif cur and len(p) > 3 + i and p[0] == '' and p[1] in ('f', 'm'): cur[1][p[1], p[2], p[3]] = p[3 + i] or p[3]
    return out


a, b = read(legacy, 'named'), read(ornithe, 'intermediary')
with open(W + '/map.tiny', 'w', encoding='utf-8') as t:
    t.write('tiny\t2\t0\tofficial\tlegacy\tintermediary\n')
    for c in a.keys() | b.keys():
        x, y = a.get(c, (c, {})), b.get(c, (c, {})); t.write(f'c\t{c}\t{x[0]}\t{y[0]}\n')
        for k in x[1].keys() | y[1].keys(): t.write(f'\t{k[0]}\t{k[1]}\t{k[2]}\t{x[1].get(k, k[2])}\t{y[1].get(k, k[2])}\n')

remap = lambda i, o, f, to, *cp: g['java']('-cp', g['remapper'](), 'net.fabricmc.tinyremapper.Main', i, o, W + '/map.tiny', f, to, *cp)
named = W + '/legacy-named.jar'; remap(os.path.join(g['SERVERS'], V + '.jar'), named, 'official', 'legacy', '--ignoreconflicts')
java = [os.path.join(r, f) for r, _, fs in os.walk(HERE + '/src/main/java') for f in fs]
r = subprocess.run([g['JH'] + 'javac', '--release', '8', '-Xlint:-options', '-proc:none', '-nowarn', '-g', '-encoding', 'UTF-8', '-d', W + '/classes', '-cp', ':'.join([named] + g['libs']()), *java],
                   env=g['ENV'], capture_output=True, text=True)
if r.returncode: raise SystemExit(r.stderr[-6000:])
with zipfile.ZipFile(W + '/dev.jar', 'w', zipfile.ZIP_DEFLATED) as z:
    for base in (W + '/classes', HERE + '/src/main/resources'):
        for r, _, fs in os.walk(base):
            for f in fs:
                p = os.path.join(r, f); d = open(p, 'rb').read()
                if f == 'fabric.mod.json': d = d.replace(b'${version}', VERSION.encode())
                z.writestr(os.path.relpath(p, base), d)
    z.write(HERE + '/LICENSE.txt', 'LICENSE.txt')
out = os.path.join(HERE, '..', f'phosphor-legacy-ornithe-mc1.12-{VERSION}.jar')
if os.path.exists(out): os.remove(out)
remap(W + '/dev.jar', out, 'legacy', 'intermediary', named, *g['libs'](), '--mixin', '--ignoreconflicts'); print(os.path.basename(out), os.path.getsize(out) // 1024, 'KB')  # conflicts: only in mob AI, unused here
