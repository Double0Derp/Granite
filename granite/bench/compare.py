#!/usr/bin/env python3
"""Compare Minecraft servers on your own machine, with the same tests Granite's published numbers use.

    python compare.py --java "C:\\Program Files\\Eclipse Adoptium\\jdk-25\\bin\\java.exe" --mem 6G --rounds 3 ^
        granite=granite-26.4-0.4.1-beta.jar vanilla=server.jar calcite=calcite-26.4-beta-4-windows-x86_64.exe

Each NAME=FILE is one server. A .jar runs with Java; anything else runs as a program. Servers are tested
in turn, round after round, so a slow moment on your PC doesn't land on one server only.

Tests (console commands only, no players):
  load  copies the saved world (world-26.4/, or the one --world names; 1,024 chunks, about 25,000 entities) and force-loads it
  gen   force-loads the same 1,024 chunks in a brand-new world (seed 12345)
Measured: startup, time until every chunk is loaded, median tick time 30 s afterwards, and peak memory.

Uses only Python's standard library. Results go to results.jsonl and a table at the end.
"""
import argparse, ctypes, json, os, re, shutil, statistics, subprocess, sys, threading, time

HERE = os.path.dirname(os.path.abspath(__file__))
R = 16  # chunks -16..15 on both axes = 1024 chunks
TICK_AFTER = 30  # seconds after the last chunk loaded before reading tick times
WINDOWS = os.name == 'nt'


# ------------------------------------------------------------------ memory of a process, any OS
if WINDOWS:
    from ctypes import wintypes

    class PMC(ctypes.Structure):
        _fields_ = [('cb', wintypes.DWORD), ('PageFaultCount', wintypes.DWORD),
                    ('PeakWorkingSetSize', ctypes.c_size_t), ('WorkingSetSize', ctypes.c_size_t),
                    ('QuotaPeakPagedPoolUsage', ctypes.c_size_t), ('QuotaPagedPoolUsage', ctypes.c_size_t),
                    ('QuotaPeakNonPagedPoolUsage', ctypes.c_size_t), ('QuotaNonPagedPoolUsage', ctypes.c_size_t),
                    ('PagefileUsage', ctypes.c_size_t), ('PeakPagefileUsage', ctypes.c_size_t)]

    def peak_rss_kb(proc):
        k32 = ctypes.WinDLL('kernel32', use_last_error=True)
        psapi = ctypes.WinDLL('psapi', use_last_error=True)
        h = k32.OpenProcess(0x0400 | 0x0010, False, proc.pid)  # QUERY_INFORMATION | VM_READ
        if not h:
            return 0
        try:
            c = PMC(); c.cb = ctypes.sizeof(PMC)
            ok = psapi.GetProcessMemoryInfo(h, ctypes.byref(c), c.cb)
            return c.PeakWorkingSetSize // 1024 if ok else 0
        finally:
            k32.CloseHandle(h)
else:
    def peak_rss_kb(proc):
        try:  # Linux
            for line in open(f'/proc/{proc.pid}/status'):
                if line.startswith('VmHWM:'):
                    return int(line.split()[1])
        except OSError:
            pass
        try:  # macOS: current size, sampled often
            out = subprocess.run(['ps', '-o', 'rss=', '-p', str(proc.pid)], capture_output=True, text=True).stdout
            return int(out.strip() or 0)
        except (OSError, ValueError):
            return 0


# ------------------------------------------------------------------ one run
def run(template, cmd, scenario, out, world):
    if os.path.exists(out):
        shutil.rmtree(out)
    shutil.copytree(template, out, symlinks=True)
    if scenario == 'load':
        shutil.copytree(world, os.path.join(out, 'world'))
    log_path = os.path.join(out, 'bench.log')
    logf = open(log_path, 'wb')
    t_start = time.time()
    flags = subprocess.CREATE_NEW_PROCESS_GROUP if WINDOWS else 0
    p = subprocess.Popen(cmd, cwd=out, stdin=subprocess.PIPE, stdout=logf, stderr=subprocess.STDOUT, creationflags=flags)
    peak = [0]

    def watch():
        while p.poll() is None:
            peak[0] = max(peak[0], peak_rss_kb(p))
            time.sleep(0.25)
    threading.Thread(target=watch, daemon=True).start()

    def send(s):
        try:
            p.stdin.write((s + '\n').encode()); p.stdin.flush()
        except OSError:
            pass

    def text():
        with open(log_path, 'rb') as f:
            return f.read().decode('utf-8', 'replace')

    def wait_for(pattern, timeout, after=0):
        end = time.time() + timeout
        while time.time() < end:
            m = list(re.finditer(pattern, text()[after:]))
            if m:
                return m
            if p.poll() is not None:
                return None
            time.sleep(0.05)
        return None

    res = {'scenario': scenario}
    if not wait_for(r'Done \(', 600):
        res['error'] = 'did not start'; p.kill(); logf.close(); return res
    res['startup_s'] = round(time.time() - t_start, 2)

    pts = [(cx * 16 + 8, cz * 16 + 8) for cx in range(-R, R) for cz in range(-R, R)]
    groups = {}
    for i in range(0, len(pts), 64):
        cond = ' '.join(f'if loaded {x} 64 {z}' for x, z in pts[i:i + 64])
        groups[f'LG{i // 64}X'] = f'execute {cond} run say LG{i // 64}X'

    mark = len(text())
    t0 = time.time()
    for x in (-R * 16, 0):
        for z in (-R * 16, 0):
            send(f'forceload add {x} {z} {x + R * 16 - 1} {z + R * 16 - 1}')
    chunks_s, counts = None, []
    while time.time() - t0 < 600:
        if chunks_s is None:
            for c in list(groups.values()):
                send(c)
        send('execute if entity @e')
        time.sleep(0.25)
        t = text()[mark:]
        if chunks_s is None:
            for k in [k for k in groups if k in t]:
                del groups[k]
            if not groups:
                chunks_s = round(time.time() - t0, 2)
        c = [int(m) for m in re.findall(r'Test passed[,.] [Cc]ount: (\d+)', t)]
        if c:
            counts.append((time.time() - t0, c[-1]))
        if chunks_s is not None and time.time() - t0 > max(30, chunks_s + 10):
            break
    res['chunks_s'] = chunks_s
    if counts:
        peak_n = max(n for _, n in counts)
        res['entities'] = peak_n

    # tick query reports the last 100 ticks. At 150 ms a tick that's 15 s, so wait long enough that none of them
    # are from loading; until then the reading mixes loading ticks with normal ones.
    time.sleep(max(0, t0 + (chunks_s or 0) + TICK_AFTER - time.time()))
    mark = len(text())
    send('tick query')
    m = wait_for(r'P50: ([0-9.]+)ms', 10, mark)
    if m:
        res['mspt_p50'] = float(m[0].group(1))

    t1 = time.time()
    send('stop')
    try:
        p.wait(timeout=300)
    except subprocess.TimeoutExpired:
        p.kill(); res['error'] = 'stop timed out'
    res['stop_s'] = round(time.time() - t1, 2)
    res['peak_mb'] = round(peak[0] / 1024)
    logf.close()
    return res


# ------------------------------------------------------------------ setup
def command_for(path, java, mem):
    if path.lower().endswith('.jar'):
        return [java, f'-Xmx{mem}', '-jar', os.path.basename(path), 'nogui']
    return [os.path.abspath(path), 'nogui']


def prepare(name, path, cmd, work):
    """A warmed-up folder per server: first start downloads what it needs; the world it made is deleted."""
    tpl = os.path.join(work, 'templates', name)
    stamp = os.path.join(tpl, '.ready')
    if os.path.exists(stamp) and open(stamp).read() == f'{os.path.getsize(path)}:{os.path.getmtime(path)}':
        return tpl
    shutil.rmtree(tpl, ignore_errors=True)
    os.makedirs(tpl)
    shutil.copy2(path, os.path.join(tpl, os.path.basename(path)))
    if not path.lower().endswith('.jar') and not WINDOWS:
        os.chmod(os.path.join(tpl, os.path.basename(path)), 0o755)
    shutil.copy2(os.path.join(HERE, 'server.properties'), os.path.join(tpl, 'server.properties'))
    with open(os.path.join(tpl, 'eula.txt'), 'w') as f:
        f.write('# You accepted the Minecraft EULA (https://aka.ms/MinecraftEULA) by running this benchmark\neula=true\n')
    print(f'  preparing {name} (first start)...', flush=True)
    log = open(os.path.join(tpl, 'warm.log'), 'wb')
    p = subprocess.Popen(cmd, cwd=tpl, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT)
    end = time.time() + 900
    while time.time() < end and p.poll() is None:
        if 'Done (' in open(os.path.join(tpl, 'warm.log'), 'rb').read().decode('utf-8', 'replace'):
            break
        time.sleep(0.5)
    try:
        p.stdin.write(b'stop\n'); p.stdin.flush()
    except OSError:
        pass
    try:
        p.wait(timeout=300)
    except subprocess.TimeoutExpired:
        p.kill()
    log.close()
    for d in ('world', 'logs'):
        shutil.rmtree(os.path.join(tpl, d), ignore_errors=True)
    with open(stamp, 'w') as f:
        f.write(f'{os.path.getsize(path)}:{os.path.getmtime(path)}')
    return tpl


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('servers', nargs='+', help='NAME=FILE, e.g. granite=granite-26.4-0.4.1-beta.jar')
    ap.add_argument('--java', default='java', help='Java executable (25 for 26.x, 21 or newer for 1.21.11)')
    ap.add_argument('--world', default='world-26.4', help='saved world for the load test, next to this script (world-26.4 or world-1.21.11)')
    ap.add_argument('--mem', default='4G', help='maximum heap for Java servers, same for each (default 4G)')
    ap.add_argument('--rounds', type=int, default=3)
    ap.add_argument('--tests', default='load,gen')
    ap.add_argument('--work', default=os.path.join(HERE, 'work'))
    a = ap.parse_args()

    world = a.world if os.path.isabs(a.world) else os.path.join(HERE, a.world)
    servers = []
    for s in a.servers:
        name, _, path = s.partition('=')
        path = os.path.abspath(path)
        if not os.path.isfile(path):
            sys.exit(f'Not found: {path}')
        servers.append((name, path, command_for(path, a.java, a.mem)))
    os.makedirs(a.work, exist_ok=True)
    print('Preparing servers')
    tpls = {name: prepare(name, path, cmd, a.work) for name, path, cmd in servers}
    # Programs (not jars) run by full path: Windows looks for a bare name next to Python, not in the server folder.
    servers = [(name, path, cmd if path.lower().endswith('.jar') else [os.path.join(tpls[name], os.path.basename(path))] + cmd[1:])
               for name, path, cmd in servers]

    results = os.path.join(HERE, 'results.jsonl')
    rows = []
    tests = a.tests.split(',')
    total = a.rounds * len(tests) * len(servers)
    n = 0
    for rnd in range(1, a.rounds + 1):
        for test in tests:
            order = servers if rnd % 2 else list(reversed(servers))
            for name, path, cmd in order:
                n += 1
                print(f'[{n}/{total}] round {rnd}, {test}, {name} ...', end=' ', flush=True)
                r = run(tpls[name], cmd, test, os.path.join(a.work, 'runs', f'{test}-{name}-{rnd}'), world)
                r.update(server=name, round=rnd)
                rows.append(r)
                with open(results, 'a') as f:
                    f.write(json.dumps(r) + '\n')
                print(r.get('error') or f"chunks {r.get('chunks_s')} s, startup {r.get('startup_s')} s, "
                      f"tick {r.get('mspt_p50')} ms, peak {r.get('peak_mb')} MB")

    print('\nMedians (all runs in results.jsonl)')
    print(f"{'test':5} {'server':10} {'startup s':>10} {'chunks s':>9} {'tick ms':>8} {'peak MB':>8}")
    for test in tests:
        for name, _, _ in servers:
            rs = [r for r in rows if r['server'] == name and r['scenario'] == test and 'error' not in r]
            med = lambda k: (f"{statistics.median([r[k] for r in rs if r.get(k) is not None]):.1f}"
                             if any(r.get(k) is not None for r in rs) else '-')
            print(f"{test:5} {name:10} {med('startup_s'):>10} {med('chunks_s'):>9} {med('mspt_p50'):>8} {med('peak_mb'):>8}")
    print(f'\nCPU threads: {os.cpu_count()}')


if __name__ == '__main__':
    main()
