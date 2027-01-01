#!/usr/bin/env python3
"""Makes Granite's copies of C2ME for 1.18.1 to 1.19.3 from the releases on Modrinth, with one scheduler per dimension.

These releases share one scheduler, which starts only as many chunk tasks at a time as there are worker threads. Tasks of one
dimension can wait for the main thread while that waits for a chunk of another dimension, which then never gets its turn: the
server hangs. (Reliably, with 2 threads: generate land in the Nether, then in the End.) From 1.19.4 on C2ME has a scheduler
per dimension too.

  python3 build.py        needs JAVA_HOME (17 or newer) and ../../server/bundle/mc1.19.4/libs for ASM (scripts/fetch_bundle.py)
"""
import glob, io, json, os, shutil, subprocess, tempfile, urllib.request, zipfile
HERE = os.path.dirname(os.path.abspath(__file__))
JAVA = os.path.join(os.environ['JAVA_HOME'], 'bin', '')
ASM = glob.glob(os.path.join(HERE, '..', '..', 'server', 'bundle', 'mc1.19.4', 'libs', 'asm-[0-9]*.jar'))[0]
FOR = {'1.18.1': '0.2.0+alpha.6.55+1.18.1', '1.18.2': '0.2.0+alpha.7.40+1.18.2', '1.19': '0.2.0+alpha.8.2+1.19', '1.19.1': '0.2.0+alpha.8.33+1.19.1',
       '1.19.2': '0.2.0+alpha.9.11+1.19.2', '1.19.3': '0.2.0+alpha.10.0+1.19.3'}
PKG = 'com/ishland/c2me/base/common/scheduler/'
OLD = 'com/ishland/c2me/common/threading/scheduler/'  # 1.18.1, where C2ME isn't split into modules


def get(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'Double0Derp/Granite (granitelauncher.com)'}), timeout=60).read()


def rewrite(data, change, extra=()):
    out = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as a, zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as b:
        for name, body in [(n, change(n, a.read(n))) for n in a.namelist()] + list(extra):
            entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)); entry.compress_type = zipfile.ZIP_DEFLATED
            b.writestr(entry, body)
    return out.getvalue()


def patch(what, data, pkg=PKG):
    f = os.path.join(TMP, 'x.class'); open(f, 'wb').write(data)
    subprocess.run([JAVA + 'java', '-cp', ASM, os.path.join(HERE, 'Patch.java'), what, pkg, f], check=True)
    return open(f, 'rb').read()


def base(name, data):
    return patch('thread', data) if name == PKG + 'SchedulerThread.class' else data


def worldgen(name, data):
    return patch('utils', data) if name == 'com/ishland/c2me/threading/worldgen/common/ChunkStatusUtils.class' else data


def compiled(jar, pkg, extra=''):
    """Schedulers.class for the package that this C2ME has its scheduler in"""
    open(os.path.join(TMP, 'base.jar'), 'wb').write(jar)
    src = open(os.path.join(HERE, 'Schedulers.java')).read().replace(PKG[:-1].replace('/', '.'), pkg[:-1].replace('/', '.'))
    f = os.path.join(TMP, 'Schedulers.java'); open(f, 'w').write(src[:src.rindex('}')] + extra + '}\n')
    out = os.path.join(TMP, 'out'); shutil.rmtree(out, ignore_errors=True)
    subprocess.run([JAVA + 'javac', '--release', '17', '-proc:none', '-cp', os.path.join(TMP, 'base.jar'), '-d', out, f], check=True)
    return (pkg + 'Schedulers.class', open(os.path.join(out, pkg, 'Schedulers.class'), 'rb').read())


NOTIFY = '''
    /** Tickets of any dimension changed: every scheduler sorts its chunks anew. */
    public static void notifyPriorityChange(SchedulerThread shared) {
        shared.notifyPriorityChange();
        ALL.values().forEach(SchedulerThread::notifyPriorityChange);
    }
'''


def single(name, data):
    """C2ME for 1.18.1: everything in one jar"""
    if name == OLD + 'SchedulerThread.class':
        return patch('thread', data, OLD)
    if name == 'com/ishland/c2me/common/threading/worldgen/ChunkStatusUtils.class':
        return patch('utils', data, OLD)
    if name.startswith('com/ishland/c2me/mixin/threading/worldgen/MixinChunkTicketManager'):
        return patch('notify', data, OLD)
    return mod(name, data)


def mod(name, data):
    if name.startswith('META-INF/jars/c2me-threading-worldgen-'):
        return rewrite(data, worldgen)
    if name.startswith('META-INF/jars/c2me-base-'):
        return rewrite(data, base, [compiled(rewrite(data, base), PKG)])
    if name == 'fabric.mod.json':
        c = json.loads(data); c['version'] += '.granite.1'
        return json.dumps(c, indent=2).encode()
    return data


with tempfile.TemporaryDirectory() as TMP:
    versions = json.loads(get('https://api.modrinth.com/v2/project/c2me-fabric/version'))
    for mc, number in FOR.items():
        f = next(v for v in versions if v['version_number'] == number)['files'][0]
        out = f'c2me-fabric-mc{mc}-{number.rsplit("+", 1)[0]}.granite.1.jar'
        data = get(f['url'])
        if mc == '1.18.1':
            data = rewrite(data, single, [compiled(rewrite(data, single), OLD, NOTIFY)])
        else:
            data = rewrite(data, mod)
        open(os.path.join(HERE, '..', out), 'wb').write(data); print(out)
