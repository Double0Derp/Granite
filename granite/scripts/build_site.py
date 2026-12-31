#!/usr/bin/env python3
"""Puts the built jars and measured numbers on the site.

  python3 scripts/build_site.py               run from granite/ after building every version in versions/
  python3 scripts/build_site.py --page        rewrites the pages only and leaves docs/downloads as it is

Copies the server and core jars to docs/downloads (with checksums) and rewrites the parts of docs/index.html and
docs/server/index.html between <!--x--> and <!--/x--> markers.
"""
import glob, hashlib, html, io, json, os, re, shutil, sys, zipfile

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
DOCS = os.path.join(ROOT, '..', 'docs')
OUT = os.path.join(DOCS, 'downloads')


def props(path):
    return dict(l.strip().split('=', 1) for l in open(path, encoding='utf-8') if '=' in l and not l.startswith('#'))


def fill(path, parts):
    s = open(path, encoding='utf-8').read()
    for key, text in parts.items():
        s, n = re.subn(rf'(<!--{key}-->).*?(<!--/{key}-->)', lambda m: m[1] + text + m[2], s, flags=re.S)
        assert n, f'{path}: no {key} marker'
    open(path, 'w', encoding='utf-8').write(s)


version = props(os.path.join(ROOT, 'gradle.properties'))['mod_version']


def edition(mc):
    """The name people know the version by: 1.16.3, beta-1.7.3, alpha-1.2.6. Downloads are called after it."""
    return {'a': 'alpha-', 'b': 'beta-'}.get(mc[0], '') + mc.lstrip('ab')


PAGE = '--page' in sys.argv


kept = set()


def same(a, b):
    """Whether two jars hold the same files. Their bytes can differ all the same, because jars store build times."""
    if not os.path.exists(b):
        return False
    with zipfile.ZipFile(a) as x, zipfile.ZipFile(b) as y:
        parts = [{n: z.getinfo(n).CRC for n in z.namelist()} for z in (x, y)]
        diff = {n for n in parts[0].keys() | parts[1].keys() if parts[0].get(n) != parts[1].get(n)}
        nested = lambda n: n.endswith('.jar') and all(n in q for q in parts)
        return all(nested(n) and crcs(x.read(n)) == crcs(y.read(n)) for n in diff)


def crcs(data):
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        return {n: z.getinfo(n).CRC for n in z.namelist()}


def add(p, server, core):
    p['jar'], p['core'] = f"granite-{edition(p['minecraft_version'])}.jar", f"granite-core-{edition(p['minecraft_version'])}.jar"
    if not PAGE:
        for src, name in ((server, p['jar']), (core, p['core'])):
            dst = os.path.join(OUT, name)
            if not same(src, dst):
                shutil.copy(src, dst); print('new', name)
        kept.update((p['jar'], p['core']))
    p['size'] = f"{os.path.getsize(os.path.join(OUT, p['jar'])) / 1048576:.1f} MB"


vs = [props(f) for f in glob.glob(os.path.join(ROOT, 'versions', '*.properties'))]
vs = [p for p in vs if p.get('released') != 'no']      # still being tested
vs.sort(key=lambda p: [int(x) for x in p['minecraft_version'].split('.')], reverse=True)
if PAGE:
    vs = [p for p in vs if os.path.exists(os.path.join(OUT, f"granite-{p['minecraft_version']}.jar"))]
os.makedirs(OUT, exist_ok=True)
for p in vs:
    mc = p['minecraft_version']
    own = p.get('mod_version', version)
    add(p, os.path.join(ROOT, 'server', 'build', f'mc{mc}', 'libs', f'granite-{mc}-{own}.jar'),
        os.path.join(ROOT, 'core', 'build', f'mc{mc}', 'libs', f'granite-core-mc{mc}-{own}.jar'))
# The oldest servers (old/build.py). Only versions in old/tested.json are listed.
OLD = os.path.join(ROOT, 'old')
old = []
tested = {t['id'] for t in json.load(open(os.path.join(OLD, 'tested.json')))}
for v in json.load(open(os.path.join(OLD, 'versions.json'))):
    d = os.path.join(OLD, 'build', v['id'])
    p = {'minecraft_version': v['id'], 'java_version': '8', 'own': not v['mojang']}
    if v['id'] not in tested:
        continue
    add(p, os.path.join(d, f'granite-{v["id"]}-{version}.jar'), os.path.join(d, f'granite-core-mc{v["id"]}-{version}.jar'))
    old.append(p)
vs += old
if not PAGE:
    for n in os.listdir(OUT):
        if n not in kept:
            os.remove(os.path.join(OUT, n)); print('removed', n)
with open(os.path.join(OUT, 'SHA256SUMS.txt'), 'w') as f:
    for n in sorted(os.listdir(OUT)):
        if n.endswith('.jar'):
            f.write(hashlib.sha256(open(os.path.join(OUT, n), 'rb').read()).hexdigest() + '  ' + n + '\n')

groups = {}
for p in vs:
    mc = p['minecraft_version']
    groups.setdefault('Minecraft Alpha' if mc[0] == 'a' else 'Minecraft Beta' if mc[0] == 'b' else 'Minecraft 1.0 to 1.3' if re.match(r'1\.[0-3](\.|$)', mc)
                      else 'Minecraft 26' if mc.startswith('26') else 'Minecraft ' + '.'.join(mc.split('.')[:2]), []).append(p)
def label(mc):
    return {'a': 'Alpha ', 'b': 'Beta '}.get(mc[0], '') + mc.lstrip('ab')
java = lambda p: f"Java {p['java_version']}" + (' or newer' if p['java_version'] != '25' else '')
options = ''.join(f'<optgroup label="{g}">' + ''.join(
    f'<option value="{p["minecraft_version"]}" data-jar="{p["jar"]}" data-size="{p["size"]}" data-java="{java(p)}"{" data-own" if p.get("own") else ""}>{label(p["minecraft_version"])}</option>' for p in ps)
    + '</optgroup>' for g, ps in groups.items())


esc = html.escape
rows = ''
for g, ps in groups.items():
    javas, own = {java(p) for p in ps}, [bool(p.get('own')) for p in ps]
    need = f'Needs {javas.pop()}' + (' and your own copy of the original server.jar' if all(own) else '') if len(javas) == 1 else 'The Java you need is on each version'
    rows += f'\n    <div class="era"><h3>{g}</h3><p>{need}.</p>\n      <ul>'
    for p in ps:
        small = [java(p).replace(' or newer', '+')] if javas else []
        small += ['your server.jar'] if p.get('own') and not all(own) else []
        name = re.sub('^(Alpha|Beta) ', '', label(p['minecraft_version']))
        rows += (f'<li><a href="/downloads/{p["jar"]}" download aria-label="Download Granite {label(p["minecraft_version"])}">{name}'
                 + ''.join(f'<small>{t}</small>' for t in small) + '</a></li>')
    rows += '</ul></div>'
rows += '\n    '
cores = ' '.join(f'<a href="/downloads/{p["core"]}" download>{label(p["minecraft_version"])}</a>' for p in vs)


def ends(v):
    """'12.3–14.1 s' as (12.3, 14.1)"""
    n = [float(x) for x in re.findall(r'[\d.]+', v)]
    return n[0], n[-1]


pub = json.load(open(os.path.join(ROOT, 'bench', 'published.json'), encoding='utf-8'))
panels = ''
for mc, b in pub.items():
    panels += (f'\n    <section class="panel" id="speed-{mc.replace(".", "-")}" data-v="{mc}" data-fabric="{b["race"][0]}" data-granite="{b["race"][1]}">\n'
               f'      <h3>Minecraft {mc}</h3>\n      <div class="tests">')
    for name, sub, *vals in b['rows']:
        top = max(ends(v)[1] for v in vals)
        panels += f'\n      <div class="test"><h4>{esc(name)}{f" <small>{esc(sub)}</small>" if sub else ""}</h4><dl>'
        for s, v in zip(b['servers'], vals):
            lo, hi = ends(v)
            panels += (f'<div{" class=g" if s == "Granite" else ""}><dt>{s}</dt><dd><i style="--lo:{lo / top:.3f};--hi:{hi / top:.3f}"></i><span>{esc(v)}</span></dd></div>')
        panels += '</dl></div>'
    panels += '\n      </div>\n' + (f'      <p class="note">{esc(b["note"])}</p>\n' if b['note'] else '') + '    </section>'
first = vs[0]
fill(os.path.join(DOCS, 'index.html'), {
    'options': options, 'rows': rows, 'panels': panels + '\n    ', 'cores': cores, 'count': str(len(vs)),
    'first': f'<a class="btn" id="dl" href="/downloads/{first["jar"]}" download>Download Granite {first["minecraft_version"]}</a>\n        <p class="fine" id="dl-info">{first["size"]}. Needs {java(first)}.</p>',
    'build': max([version] + [p['mod_version'] for p in vs if 'mod_version' in p], key=lambda v: [int(x) for x in v.split('.')]),
    'cmd': f'<code id="cmd">java -Xms4G -Xmx4G -jar {first["jar"]} nogui</code>'})
print(len(vs), 'versions,', round(sum(os.path.getsize(os.path.join(OUT, f)) for f in os.listdir(OUT)) / 1e6), 'MB')
