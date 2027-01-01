#!/usr/bin/env python3
"""Builds Granite for the oldest servers (Alpha 0.1.0 to 1.3.2) and for 1.12 to 1.12.2: one jar per version.

  python3 old/build.py b1.7.3 [more versions | all] [--dev]     jars go to old/build/<version>/
  python3 old/build.py --named b1.7.3                           old/build/<version>/named.jar to read or decompile

Core sources live in old/core/<layer>/{java,resources}. A layer is a version (b1.7.3), a range from older to newer
(b1.3-1647..b1.7.3) or "common". A version compiles every layer it is in; for the same file the layer serving fewer
versions wins, and a layer's exclude.txt drops files. Code uses Ornithe's feather names and Java 8, and mixins are
plain Mixin/MixinExtras; no refmap is needed. Every class in dev/granite/old/mixin is listed in the mixin config.
Mixins that access hidden members of the game use @Shadow, @Accessor or @Invoker.
"""
import glob, hashlib, io, json, os, re, shutil, subprocess, sys, urllib.request, zipfile

HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.join(HERE, '..'); OUT = os.path.join(HERE, 'build')
CACHE = os.environ.get('GRANITE_OLD_CACHE', os.path.join(OUT, 'cache'))
SERVERS = os.environ.get('GRANITE_OLD_SERVERS', os.path.join(OUT, 'servers'))  # <version>.jar: your own server jars
JH = os.environ['JAVA_HOME'] + '/bin/'
ENV = {k: v for k, v in os.environ.items() if k not in ('JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS')}
UA = {'User-Agent': 'Double0Derp/Granite (granitelauncher.com)'}
VS = json.load(open(os.path.join(HERE, 'versions.json')))
ORDER = [v['id'] for v in reversed(VS)]  # oldest first
ORN = 'https://maven.ornithemc.net/releases/net/ornithemc/'
CEN = 'https://maven-central.storage-download.googleapis.com/maven2/'
TOOLS = [f'https://maven.fabricmc.net/net/fabricmc/{a}/{b}/{a}-{b}.jar' for a, b in (('tiny-remapper', '0.15.0'), ('mapping-io', '0.8.0'))]
MODVER = re.search(r'mod_version=(.*)', open(os.path.join(ROOT, 'gradle.properties')).read())[1].strip()


def fetch(url, name=None):
    p = os.path.join(CACHE, name or url.rsplit('/', 1)[1])
    if not os.path.exists(p):
        os.makedirs(CACHE, exist_ok=True)
        d = urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=90).read()
        open(p + f'.{os.getpid()}', 'wb').write(d); os.replace(p + f'.{os.getpid()}', p)
    return p


def java(*a):
    r = subprocess.run([JH + 'java', '-Xmx1G', *a], env=ENV, capture_output=True, text=True)
    if r.returncode: raise SystemExit((r.stdout + r.stderr)[-3000:])


def libs():
    d = os.path.join(ROOT, 'server', 'bundle', 'mc26.4', 'libs')  # same Fabric Loader, Mixin and ASM as every Granite jar
    return [f for f in sorted(glob.glob(d + '/*.jar')) if 'intermediary' not in f]


def names(v):
    """What Ornithe calls this version: some were released twice."""
    return next(x for x in VS if x['id'] == v).get('names', v)


def feather(v):
    v = names(v)
    meta = json.load(open(fetch(f'https://meta.ornithemc.net/v3/versions/gen2/feather/{v}', f'feather-{v}.json')))[0]
    b = meta['version']
    return zipfile.ZipFile(fetch(f'{ORN}feather-gen2/{b}/feather-gen2-{b}-mergedv2.jar')).read('mappings/mappings.tiny')


def remapper():
    return ':'.join([fetch(u) for u in TOOLS] + [l for l in libs() if '/asm' in l])


def named(v):
    d = os.path.join(OUT, v); os.makedirs(d, exist_ok=True); n = d + '/named.jar'
    if not os.path.exists(n):
        m = feather(v); open(d + '/map.tiny', 'wb').write(m)
        src = 'serverOfficial' if b'serverOfficial' in m.split(b'\n', 1)[0] else 'official'
        java('-cp', remapper(), 'net.fabricmc.tinyremapper.Main', os.path.join(SERVERS, v + '.jar'), n, d + '/map.tiny', src, 'named', '--ignoreconflicts')
    return n


def layers(v):
    def span(n):
        if n == 'common': return ORDER
        a, _, b = n.partition('..'); return ORDER[ORDER.index(a):ORDER.index(b or a) + 1]
    ls = [n for n in os.listdir(HERE + '/core') if os.path.isdir(f'{HERE}/core/{n}') and v in span(n)]
    return sorted(ls, key=lambda n: -len(span(n)) - (n == 'common'))


def pick(v, kind):
    chosen = {}
    for l in layers(v):
        ex = f'{HERE}/core/{l}/exclude.txt'
        if kind == 'java' and os.path.exists(ex):
            for line in open(ex):
                if line.strip() and line[0] != '#': chosen.pop(line.strip(), None)
        base = f'{HERE}/core/{l}/{kind}'
        for r, _, fs in os.walk(base):
            for f in fs: chosen[os.path.relpath(os.path.join(r, f), base)] = os.path.join(r, f)
    return chosen


def core(v):
    d = os.path.join(OUT, v); n = named(v); cls = d + '/classes'; shutil.rmtree(cls, ignore_errors=True); os.makedirs(cls)
    src = pick(v, 'java'); mix = fetch(CEN + 'io/github/llamalad7/mixinextras-fabric/0.5.5/mixinextras-fabric-0.5.5.jar')
    r = subprocess.run([JH + 'javac', '--release', '8', '-Xlint:-options', '-proc:none', '-nowarn', '-g', '-d', cls, '-cp', ':'.join([n, mix] + libs()), *src.values()], env=ENV, capture_output=True, text=True)
    if r.returncode: raise SystemExit(f'{v}: compile failed\n' + r.stderr[-6000:])
    for rel, f in pick(v, 'resources').items():
        t = open(f, encoding='utf-8').read().replace('${version}', MODVER).replace('${mixins}', ', '.join(
            f'"{os.path.basename(s)[:-5]}"' for s in sorted(src) if s.startswith('dev/granite/old/mixin/')))
        os.makedirs(os.path.dirname(f'{cls}/{rel}'), exist_ok=True); open(f'{cls}/{rel}', 'w', encoding='utf-8').write(t)
    dev = d + '/core-dev.jar'; out = d + f'/granite-core-mc{v}-{MODVER}.jar'
    with zipfile.ZipFile(dev, 'w', zipfile.ZIP_DEFLATED) as z:
        for r, _, fs in os.walk(cls):
            for f in fs: z.write(os.path.join(r, f), os.path.relpath(os.path.join(r, f), cls))
    if os.path.exists(out): os.remove(out)
    java('-cp', remapper(), 'net.fabricmc.tinyremapper.Main', dev, out, d + '/map.tiny', 'named', 'intermediary', n, mix, *[l for l in libs()], '--mixin')
    return out


def launcher():
    d = os.path.join(OUT, 'launcher')
    src = glob.glob(ROOT + '/server/src/main/java/dev/granite/launcher/*.java')
    if not os.path.exists(d + '/.ok') or os.path.getmtime(d + '/.ok') < max(map(os.path.getmtime, src)):
        shutil.rmtree(d, ignore_errors=True); os.makedirs(d)
        subprocess.run([JH + 'javac', '--release', '8', '-Xlint:-options', '-d', d, *src], check=True, env=ENV)
        open(d + '/.ok', 'w').close()
    return d


def server(v):
    c = core(v); d = os.path.join(OUT, v); out = f'{d}/granite-{v}-{MODVER}.jar'; info = next(x for x in VS if x['id'] == v)
    o = names(v); inter = fetch(f'{ORN}calamus-intermediary-gen2/{o}/calamus-intermediary-gen2-{o}.jar'); services, seen = {}, set()
    with zipfile.ZipFile(out + '.tmp', 'w', zipfile.ZIP_DEFLATED) as z:
        def put(n, b):
            if n not in seen: seen.add(n); z.writestr(n, b)
        put('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nMain-Class: dev.granite.launcher.Main\nImplementation-Title: Granite\nGranite-Version: '
            + MODVER + '\nEnable-Native-Access: ALL-UNNAMED\nAdd-Opens: java.base/java.lang java.base/java.util java.base/jdk.internal.misc\n\n'
            'Name: org/objectweb/asm/\nImplementation-Title: ASM\nImplementation-Version: 9.10.1\n\n')
        l = launcher()
        for f in glob.glob(l + '/dev/granite/launcher/*.class'): put(os.path.relpath(f, l), open(f, 'rb').read())
        put('granite/build.properties', f'version={MODVER}\nminecraft={v}\njava=8\n' + ('' if info['mojang'] else f'serverSha1={info["sha1"]}\n'))
        put('granite/mods.index', f'granite true granite/mods/granite-core-{MODVER}.jar\n' + ''.join(
            json.loads(zipfile.ZipFile(f'{ROOT}/backports/{m}').read('fabric.mod.json'))['id'] + f' true granite/mods/{m}\n' for m in info.get('mods', []))); put(f'granite/mods/granite-core-{MODVER}.jar', open(c, 'rb').read())
        for m in info.get('mods', []): put(f'granite/mods/{m}', open(f'{ROOT}/backports/{m}', 'rb').read())
        tp = open(HERE + '/THIRD-PARTY.md').read()
        if info.get('mods'):
            tp = tp.replace('gen2 | CC0-1.0 | https://github.com/OrnitheMC/calamus |', "gen2 | CC0-1.0 | https://github.com/OrnitheMC/calamus |\n| Phosphor Legacy (Granite's build for Ornithe) | 0.1.5+granite.1 | LGPL-3.0-only | https://github.com/Double0Derp/Granite/tree/main/granite/backports/phosphor-legacy-1.12 |")
            tp = tp.replace('There are no third-party mods in this jar.', 'The mod is a separate jar, extracted to `.granite/mods`. To use your own version, put it in `mods/`.')
        put('META-INF/THIRD-PARTY.md', tp)
        for j in libs() + [inter]:
            with zipfile.ZipFile(j) as y:
                for n in y.namelist():
                    if n.endswith('/') or n in ('META-INF/MANIFEST.MF', 'module-info.class') or re.match(r'META-INF/[^/]*\.(SF|RSA|DSA)$', n): continue
                    if n.startswith('META-INF/services/'):
                        services.setdefault(n, []).extend(x for x in y.read(n).decode().splitlines() if x.strip() and x[0] != '#')
                    else: put(n, y.read(n))
        for n, ls in services.items(): put(n, '\n'.join(dict.fromkeys(ls)) + '\n')
    os.replace(out + '.tmp', out); print(v, 'built', os.path.getsize(out) // 1024, 'KB; layers', ' < '.join(layers(v)), flush=True)


a = [x for x in sys.argv[1:] if not x.startswith('--')]
for v in (ORDER if a == ['all'] else a):
    print(named(v)) if '--named' in sys.argv else server(v)
