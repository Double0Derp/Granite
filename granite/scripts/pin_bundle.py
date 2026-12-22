#!/usr/bin/env python3
"""Pins the bundled mods for a Minecraft version from Modrinth: writes server/bundle/mc<version>/bundle.json
(newest Fabric build of each mod for that version, with its SHA-512) and THIRD-PARTY.md.

  python3 scripts/pin_bundle.py --mc 26.3 [--intermediary]

--intermediary adds Fabric's intermediary mappings, which obfuscated versions (1.21.x) need at runtime.
"""
import argparse, hashlib, json, os, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
BUNDLE = os.path.join(HERE, '..', 'server', 'bundle')
UA = {'User-Agent': 'Double0Derp/Granite (granitelauncher.com)'}
MODS = [  # Modrinth slug, name, source
    ('lithium', 'Lithium', 'https://github.com/CaffeineMC/lithium'),
    ('c2me-fabric', 'C2ME', 'https://github.com/RelativityMC/C2ME-fabric'),
    ('scalablelux', 'ScalableLux', 'https://github.com/RelativityMC/ScalableLux'),
    ('vmp-fabric', 'VMP', 'https://github.com/RelativityMC/VMP-fabric'),
    ('ferrite-core', 'FerriteCore', 'https://github.com/malte0811/FerriteCore'),
    ('krypton', 'Krypton', 'https://github.com/astei/krypton'),
]


def get(url):
    return json.load(urllib.request.urlopen(urllib.request.Request(url, headers=UA)))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--mc', required=True)
    ap.add_argument('--intermediary', action='store_true')
    a = ap.parse_args()
    q = urllib.parse.quote
    base = json.load(open(os.path.join(BUNDLE, 'mc26.4', 'bundle.json')))
    libs = [l for l in base['libs'] if not l['file'].startswith('intermediary-')]
    if a.intermediary:
        url = f'https://maven.fabricmc.net/net/fabricmc/intermediary/{a.mc}/intermediary-{a.mc}.jar'
        data = urllib.request.urlopen(urllib.request.Request(url, headers=UA)).read()
        sha1 = urllib.request.urlopen(url + '.sha1').read().decode().split()[0]
        assert hashlib.sha1(data).hexdigest() == sha1, 'intermediary hash mismatch'
        libs.append({'file': f'intermediary-{a.mc}.jar', 'url': url, 'sha256': hashlib.sha256(data).hexdigest()})
    mods, rows = [], []
    for slug, name, src in MODS:
        p = get(f'https://api.modrinth.com/v2/project/{slug}')
        vs = get(f'https://api.modrinth.com/v2/project/{slug}/version?loaders={q(json.dumps(["fabric"]))}'
                 f'&game_versions={q(json.dumps([a.mc]))}')
        if not vs:
            raise SystemExit(f'{slug} has no Fabric build for {a.mc}')
        v = vs[0]
        f = next(x for x in v['files'] if x['primary'])
        mods.append({'file': f['filename'], 'url': f['url'], 'sha512': f['hashes']['sha512']})
        rows.append((name, v['version_number'], p['license']['id'], src))
        print(f'{slug:12} {v["version_number"]:32} {f["filename"]}')
    out = os.path.join(BUNDLE, f'mc{a.mc}')
    os.makedirs(out, exist_ok=True)
    json.dump({'libs': libs, 'mods': mods}, open(os.path.join(out, 'bundle.json'), 'w'), indent=1)
    t = open(os.path.join(BUNDLE, 'mc26.4', 'THIRD-PARTY.md')).read()
    head, tail = t[:t.index('| Lithium')], t[t.index('\nThe mods are shipped'):]
    body = ''.join(f'| {n} | {ver} | {lic} | {s} |\n' for n, ver, lic, s in rows)
    if a.intermediary:
        head = head.replace('| ASM |', '| Intermediary mappings | ' + a.mc + ' | CC0-1.0 | https://github.com/FabricMC/intermediary |\n| ASM |', 1)
    open(os.path.join(out, 'THIRD-PARTY.md'), 'w').write(head + body + tail)


main()
