#!/usr/bin/env python3
"""Puts the built jars and measured numbers on the site.

  python3 scripts/build_site.py     run from granite/ after building every version in versions/

Copies the server and core jars to docs/downloads (with checksums) and rewrites the parts of docs/index.html and
docs/server/index.html between <!--x--> and <!--/x--> markers.
"""
import glob, hashlib, html, json, os, re, shutil, sys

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
vs = [props(f) for f in glob.glob(os.path.join(ROOT, 'versions', '*.properties'))]
vs.sort(key=lambda p: [int(x) for x in p['minecraft_version'].split('.')], reverse=True)
shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT)
for p in vs:
    mc = p['minecraft_version']
    p['jar'], p['core'] = f'granite-{mc}-{version}.jar', f'granite-core-mc{mc}-{version}.jar'
    shutil.copy(os.path.join(ROOT, 'server', 'build', f'mc{mc}', 'libs', p['jar']), OUT)
    shutil.copy(os.path.join(ROOT, 'core', 'build', f'mc{mc}', 'libs', p['core']), OUT)
    p['size'] = f"{os.path.getsize(os.path.join(OUT, p['jar'])) / 1048576:.1f} MB"
with open(os.path.join(OUT, 'SHA256SUMS.txt'), 'w') as f:
    for n in sorted(os.listdir(OUT)):
        if n.endswith('.jar'):
            f.write(hashlib.sha256(open(os.path.join(OUT, n), 'rb').read()).hexdigest() + '  ' + n + '\n')

groups = {}
for p in vs:
    mc = p['minecraft_version']
    groups.setdefault('26' if mc.startswith('26') else '.'.join(mc.split('.')[:2]), []).append(p)
java = lambda p: f"Java {p['java_version']}" + (' or newer' if p['java_version'] != '25' else '')
options = ''.join(f'<optgroup label="Minecraft {g}">' + ''.join(
    f'<option value="{p["minecraft_version"]}" data-jar="{p["jar"]}" data-size="{p["size"]}" data-java="{java(p)}">{p["minecraft_version"]}</option>' for p in ps)
    + '</optgroup>' for g, ps in groups.items())
rows = ''.join(f'\n      <tr><th scope="row">{p["minecraft_version"]}</th><td>{java(p).replace(" or newer", "+")}</td>'
               f'<td><a href="/downloads/{p["jar"]}" download>Server jar</a> <span class="size">{p["size"]}</span></td>'
               f'<td><a href="/downloads/{p["core"]}" download>Core mod</a></td></tr>' for p in vs) + '\n    '
pub = json.load(open(os.path.join(ROOT, 'bench', 'published.json'), encoding='utf-8'))
panels = ''
for i, (mc, b) in enumerate(pub.items()):
    esc = html.escape
    panels += (f'\n  <section class="panel" id="speed-{mc.replace(".", "-")}" data-v="{mc}" data-fabric="{b["race"][0]}" data-granite="{b["race"][1]}">\n'
               f'    <h3>Minecraft {mc}</h3>\n    <table class="compare"><thead><tr><th scope="col">Test</th>'
               + ''.join(f'<th scope="col"{" class=g" if s == "Granite" else ""}>{s}</th>' for s in b['servers']) + '</tr></thead><tbody>')
    for name, sub, *vals in b['rows']:
        panels += (f'\n      <tr><th scope="row">{esc(name)}{f"<small>{esc(sub)}</small>" if sub else ""}</th>'
                   + ''.join(f'<td data-label="{s}"{" class=g" if s == "Granite" else ""}>{esc(v)}</td>' for s, v in zip(b['servers'], vals)) + '</tr>')
    panels += '\n    </tbody></table>\n' + (f'    <p class="note">{esc(b["note"])}</p>\n' if b['note'] else '') + '  </section>'
first = vs[0]
fill(os.path.join(DOCS, 'index.html'), {
    'options': options, 'rows': rows, 'panels': panels + '\n  ',
    'first': f'<a class="btn" id="dl" href="/downloads/{first["jar"]}" download>Download for {first["minecraft_version"]}</a>\n        <p class="fine" id="dl-info">{first["size"]}. Needs {java(first)}.</p>',
    'cmd': f'<code id="cmd">java -Xms4G -Xmx4G -jar {first["jar"]} nogui</code>'})
print(len(vs), 'versions,', round(sum(os.path.getsize(os.path.join(OUT, f)) for f in os.listdir(OUT)) / 1e6), 'MB')
