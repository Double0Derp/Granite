#!/usr/bin/env python3
"""Points the site's downloads at a GitHub release and fills in the measured numbers.

  python3 scripts/build_site.py                      run from granite/ once the release for this version is published
  python3 scripts/build_site.py --tag v0.4.2         a release other than v<mod_version>
  python3 scripts/build_site.py --sizes-from DIR     read file sizes from a folder of jars instead of the release,
                                                     to prepare the site before the release is published

The jars themselves are never copied into the site: every download link goes to the release's own file, and the
checksum link to the release's SHA256SUMS.txt. Rewrites the parts of docs/index.html between <!--x--> and <!--/x-->
markers.
"""
import argparse, glob, html, json, os, re, sys, urllib.error, urllib.request

REPO = 'Double0Derp/Granite'
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
DOCS = os.path.join(ROOT, '..', 'docs')


def props(path):
    return dict(l.strip().split('=', 1) for l in open(path, encoding='utf-8') if '=' in l and not l.startswith('#'))


def fill(path, parts):
    s = open(path, encoding='utf-8').read()
    for key, text in parts.items():
        s, n = re.subn(rf'(<!--{key}-->).*?(<!--/{key}-->)', lambda m: m[1] + text + m[2], s, flags=re.S)
        assert n, f'{path}: no {key} marker'
    open(path, 'w', encoding='utf-8').write(s)


def release_sizes(tag):
    req = urllib.request.Request(f'https://api.github.com/repos/{REPO}/releases/tags/{tag}',
                                 headers={'Accept': 'application/vnd.github+json', 'User-Agent': 'granite-build-site'})
    try:
        rel = json.load(urllib.request.urlopen(req, timeout=30))
    except urllib.error.HTTPError as e:
        sys.exit(f'No published release {tag} on {REPO} (HTTP {e.code}). Publish it first, or use --sizes-from.')
    return {a['name']: a['size'] for a in rel['assets']}


version = props(os.path.join(ROOT, 'gradle.properties'))['mod_version']


def edition(mc):
    """The name people know the version by: 1.16.3, beta-1.7.3, alpha-1.2.6. Downloads are called after it."""
    return {'a': 'alpha-', 'b': 'beta-'}.get(mc[0], '') + mc.lstrip('ab')

ap = argparse.ArgumentParser()
ap.add_argument('--tag', default=f'v{version}')
ap.add_argument('--sizes-from', metavar='DIR')
args = ap.parse_args()
base = f'https://github.com/{REPO}/releases/download/{args.tag}'

if args.sizes_from:
    sizes = {n: os.path.getsize(os.path.join(args.sizes_from, n)) for n in os.listdir(args.sizes_from)}
else:
    sizes = release_sizes(args.tag)

vs = [props(f) for f in glob.glob(os.path.join(ROOT, 'versions', '*.properties'))]
vs.sort(key=lambda p: [int(x) for x in p['minecraft_version'].split('.')], reverse=True)
missing = []
for p in vs:
    mc = p['minecraft_version']
    p['jar'], p['core'] = f'granite-{edition(mc)}.jar', f'granite-core-{edition(mc)}.jar'
    missing += [n for n in (p['jar'], p['core']) if n not in sizes]
    p['size'] = f"{sizes.get(p['jar'], 0) / 1048576:.1f} MB"
# The edition of 26.2 that uses Granite's Rust library (built with ./gradlew build -Pmc=26.2 -Prust -Pmod_version=0.5.0)
rust = next(dict(p) for p in vs if p['minecraft_version'] == '26.2')
rust['minecraft_version'] = '26.2-rust'
rust['jar'], rust['core'] = 'granite-26.2-rust.jar', 'granite-core-26.2-rust.jar'
missing += [n for n in (rust['jar'], rust['core']) if n not in sizes]
rust['size'] = f"{sizes.get(rust['jar'], 0) / 1048576:.1f} MB"
vs.insert(next(i for i, p in enumerate(vs) if p['minecraft_version'] == '26.2') + 1, rust)
# The oldest servers (old/build.py). Only versions in old/tested.json are listed.
OLD = os.path.join(ROOT, 'old')
tested = {t['id'] for t in json.load(open(os.path.join(OLD, 'tested.json')))}
for v in json.load(open(os.path.join(OLD, 'versions.json'))):
    if v['id'] not in tested:
        continue
    p = {'minecraft_version': v['id'], 'java_version': '8', 'jar': f'granite-{edition(v["id"])}.jar', 'core': f'granite-core-{edition(v["id"])}.jar', 'own': not v['mojang']}
    missing += [n for n in (p['jar'], p['core']) if n not in sizes]
    p['size'] = f"{sizes.get(p['jar'], 0) / 1048576:.1f} MB"
    vs.append(p)
if 'SHA256SUMS.txt' not in sizes:
    missing.append('SHA256SUMS.txt')
if missing:
    sys.exit(f'{args.tag} is missing: ' + ', '.join(missing))

groups = {}
for p in vs:
    mc = p['minecraft_version']
    groups.setdefault('Minecraft Alpha' if mc[0] == 'a' else 'Minecraft Beta' if mc[0] == 'b' else 'Minecraft 1.0 to 1.3' if re.match(r'1\.[0-3](\.|$)', mc)
                      else 'Minecraft 26' if mc.startswith('26') else 'Minecraft ' + '.'.join(mc.split('.')[:2]), []).append(p)
def label(mc):
    return {'a': 'Alpha ', 'b': 'Beta '}.get(mc[0], '') + mc.lstrip('ab').replace('-rust', ' with Rust')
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
        name = re.sub('^(Alpha|Beta) | with Rust$', '', label(p['minecraft_version']))
        small += ['with Rust'] if 'rust' in p['minecraft_version'] else []
        rows += (f'<li><a href="{base}/{p["jar"]}" aria-label="Download Granite {label(p["minecraft_version"])}">{name}'
                 + ''.join(f'<small>{t}</small>' for t in small) + '</a></li>')
    rows += '</ul></div>'
rows += '\n    '
cores = ' '.join(f'<a href="{base}/{p["core"]}">{label(p["minecraft_version"])}</a>' for p in vs)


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
    'release': f'<meta name="granite-release" content="{base}">',
    'sums': f'<a href="{base}/SHA256SUMS.txt">Checksums</a>',
    'first': f'<a class="btn" id="dl" href="{base}/{first["jar"]}">Download Granite {first["minecraft_version"]}</a>\n        <p class="fine" id="dl-info">{first["size"]}. Needs {java(first)}.</p>',
    'build': version,
    'cmd': f'<code id="cmd">java -Xms4G -Xmx4G -jar {first["jar"]} nogui</code>'})
print(len(vs), 'versions, linked to', base)
