#!/usr/bin/env python3
"""Console-only server benchmark, identical for every server implementation.

usage: bench.py <template-dir> <cmd...> -- <scenario> <out-dir>
  template-dir: warmed-up server folder without a world (binary, libraries, eula, server.properties)
  scenario: load (copies the saved world named by GRANITE_BENCH_WORLD) | gen (fresh world, seed 12345)
Prints one JSON line with the results.
"""
import json, os, re, shutil, subprocess, sys, threading, time

POP = os.environ.get('GRANITE_BENCH_WORLD', 'world-26.4')  # the saved world the load test copies
R = 16  # chunks -16..15 on both axes = 1024 chunks


def main():
    sep = sys.argv.index('--')
    template, cmd = sys.argv[1], sys.argv[2:sep]
    scenario, out = sys.argv[sep + 1], sys.argv[sep + 2]
    if os.path.exists(out):
        shutil.rmtree(out)
    shutil.copytree(template, out, symlinks=True)
    if scenario == 'load':
        shutil.copytree(POP, os.path.join(out, 'world'))

    log_path = os.path.join(out, 'bench.log')
    logf = open(log_path, 'wb')
    t_start = time.time()
    p = subprocess.Popen(cmd, cwd=out, stdin=subprocess.PIPE, stdout=logf, stderr=subprocess.STDOUT)
    peak = [0]

    def rss():
        while p.poll() is None:
            try:
                for line in open(f'/proc/{p.pid}/status'):
                    if line.startswith('VmRSS:'):
                        peak[0] = max(peak[0], int(line.split()[1]))
            except OSError:
                pass
            time.sleep(0.25)
    threading.Thread(target=rss, daemon=True).start()

    def send(s):
        p.stdin.write((s + '\n').encode()); p.stdin.flush()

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
    if not wait_for(r'Done \(', 300):
        res['error'] = 'did not start'; print(json.dumps(res)); p.kill(); return
    res['startup_s'] = round(time.time() - t_start, 2)

    # one command that tests the centre of every forced chunk
    pts = [(cx * 16 + 8, cz * 16 + 8) for cx in range(-R, R) for cz in range(-R, R)]
    groups = {}
    for i in range(0, len(pts), 64):
        cond = ' '.join(f'if loaded {x} 64 {z}' for x, z in pts[i:i + 64])
        groups[f'LG{i // 64}X'] = f'execute {cond} run say LG{i // 64}X'

    mark = len(text())
    t0 = time.time()
    for x in (-R * 16, 0):
        for z in (-R * 16, 0):
            send(f'forceload add {x} {z} {x + R*16 - 1} {z + R*16 - 1}')
    chunks_s = None
    counts = []
    while time.time() - t0 < 400:
        if chunks_s is None:
            for k, c in list(groups.items()):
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
        peak_n = max(n for ts, n in counts)
        res['entities'] = peak_n
        res['entities_s'] = round(next(ts for ts, n in counts if n >= 0.99 * peak_n), 2)

    # tick time with everything loaded
    time.sleep(10)
    mark = len(text())
    send('tick query')
    m = wait_for(r'(?:Average time per tick|average)[^\n]*?([0-9.]+)\s*ms', 10, mark)
    if m:
        res['mspt'] = float(m[0].group(1))
    pct = wait_for(r'P50: ([0-9.]+)ms', 3, mark)
    if pct:
        res['mspt_p50'] = float(pct[0].group(1))

    t1 = time.time()
    send('stop')
    try:
        p.wait(timeout=180)
    except subprocess.TimeoutExpired:
        p.kill(); res['error'] = 'stop timed out'
    res['stop_s'] = round(time.time() - t1, 2)
    res['peak_rss_mb'] = round(peak[0] / 1024)
    res['exit'] = p.returncode
    res['errors_in_log'] = len(re.findall(r'/ERROR\]|Exception', text()))
    print(json.dumps(res))


main()
