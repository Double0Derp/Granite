#!/usr/bin/env python3
"""Pins what Granite bundles for a Minecraft version: writes server/bundle/mc<version>/bundle.json (each file's
address and hash) and THIRD-PARTY.md.

  python3 scripts/pin_bundle.py 1.20.1 [1.21.4 ...]

Read from versions/<version>.properties:
  mods          Modrinth slugs, comma separated. The newest build for that Minecraft version is pinned; add
                @<version number> to choose one yourself (also needed when a mod doesn't list the version).
                An https:// address or a file in backports/ works too; describe it in OTHER below.
  intermediary  fabric, legacyfabric or ornithe: whose runtime names this version uses. Empty for 26.1 and
                newer, which aren't obfuscated.
"""
import hashlib, json, os, sys, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, '..')
BUNDLE = os.path.join(ROOT, 'server', 'bundle')
UA = {'User-Agent': 'Double0Derp/Granite (granitelauncher.com)'}
FABRIC = 'https://maven.fabricmc.net/'
LOADER, MIXIN, ASM = '0.20.1', '0.17.5+mixin.0.8.7', '9.10.1'
INTERMEDIARY = {
    'fabric': ('https://maven.fabricmc.net/net/fabricmc/intermediary/{v}/intermediary-{v}.jar',
               'Fabric intermediary names', 'CC0-1.0', 'https://github.com/FabricMC/intermediary'),
    'legacyfabric': ('https://maven.legacyfabric.net/net/legacyfabric/intermediary/{v}/intermediary-{v}.jar',
                     'Legacy Fabric intermediary names', 'CC0-1.0', 'https://github.com/Legacy-Fabric/Legacy-Intermediaries'),
    'ornithe': ('https://maven.ornithemc.net/releases/net/ornithemc/calamus-intermediary/{v}/calamus-intermediary-{v}.jar',
                'Calamus intermediary names', 'CC0-1.0', 'https://github.com/OrnitheMC/calamus'),
}
NAMES = {'c2me-fabric': 'C2ME', 'vmp-fabric': 'VMP', 'ferrite-core': 'FerriteCore', 'scalablelux': 'ScalableLux',
         'lazydfu': 'LazyDFU', 'phosphor-legacy': 'Phosphor Legacy', 'alternate-current': 'Alternate Current'}

# Mods that aren't on Modrinth for the versions that use them: name, version, licence, source.
OTHER = {
    'c2me-fabric-mc1.16.5-0.2.0+alpha.5.granite.2.jar': ("C2ME (Granite's own build)", '0.2.0+alpha.5.granite.2', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports/c2me-1.16'),
    'c2me-fabric-mc1.16.1-0.2.0+alpha.5.granite.2.jar': ("C2ME (Granite's own build)", '0.2.0+alpha.5.granite.2', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports/c2me-1.16'),
    'c2me-fabric-mc1.19.3-0.2.0+alpha.10.0.granite.1.jar': ("C2ME (one scheduler per dimension, by Granite)", '0.2.0+alpha.10.0.granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'c2me-fabric-mc1.19-0.2.0+alpha.8.2.granite.1.jar': ("C2ME (one scheduler per dimension, by Granite)", '0.2.0+alpha.8.2.granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'c2me-fabric-mc1.19.1-0.2.0+alpha.8.33.granite.1.jar': ("C2ME (one scheduler per dimension, by Granite)", '0.2.0+alpha.8.33.granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'c2me-fabric-mc1.18.1-0.2.0+alpha.6.55.granite.1.jar': ("C2ME (one scheduler per dimension, by Granite)", '0.2.0+alpha.6.55.granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'c2me-fabric-mc1.18.2-0.2.0+alpha.7.40.granite.1.jar': ("C2ME (one scheduler per dimension, by Granite)", '0.2.0+alpha.7.40.granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'c2me-fabric-mc1.19.2-0.2.0+alpha.9.11.granite.1.jar': ("C2ME (one scheduler per dimension, by Granite)", '0.2.0+alpha.9.11.granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'krypton-mc1.16-0.1.2+granite.1.jar': ("Krypton (Granite's own build)", '0.1.2+granite.1', 'MIT', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports/krypton-1.16'),
    'lithium-fabric-mc1.16-0.5.1+granite.1.jar': ("Lithium (allowed on 1.16 by Granite)", 'mc1.16-0.5.1+granite.1', 'LGPL-3.0-only', 'https://github.com/Double0Derp/Granite/tree/main/granite/backports'),
    'lithium-fabric-mc1.16.1-0.5.1.jar': ('Lithium', 'mc1.16.1-0.5.1', 'LGPL-3.0-only', 'https://github.com/CaffeineMC/lithium-fabric/tree/mc1.16.1-0.5.1'),
    'phosphor-fabric-mc1.16.1-0.6.0+build.7.jar': ('Phosphor', 'mc1.16.1-0.6.0', 'LGPL-3.0-only', 'https://github.com/CaffeineMC/phosphor-fabric/tree/mc1.16.1-v0.6.0'),
}


def fetch(url):
    for attempt in range(4):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60).read()
        except OSError as e:
            err = e
    raise SystemExit(f'{url}: {err}')


def props(path):
    out = {}
    for line in open(path, encoding='utf-8'):
        if '=' in line and not line.lstrip().startswith('#'):
            k, v = line.split('=', 1)
            out[k.strip()] = v.strip()
    return out


def lib(url):
    data = fetch(url)
    sha1 = fetch(url + '.sha1').decode().split()[0]
    if hashlib.sha1(data).hexdigest() != sha1:
        raise SystemExit(f'{url}: checksum mismatch')
    return {'file': urllib.parse.unquote(url.rsplit('/', 1)[1]), 'url': url, 'sha256': hashlib.sha256(data).hexdigest()}


def pin(mc):
    p = props(os.path.join(ROOT, 'versions', f'{mc}.properties'))
    libs = [lib(f'{FABRIC}org/ow2/asm/{a}/{ASM}/{a}-{ASM}.jar') for a in ('asm', 'asm-analysis', 'asm-commons', 'asm-tree', 'asm-util')]
    libs.append(lib(f'{FABRIC}net/fabricmc/fabric-loader/{LOADER}/fabric-loader-{LOADER}.jar'))
    m = urllib.parse.quote(MIXIN)
    libs.append(lib(f'{FABRIC}net/fabricmc/sponge-mixin/{m}/sponge-mixin-{m}.jar'))
    rows = [('Fabric Loader', LOADER, 'Apache-2.0', 'https://github.com/FabricMC/fabric-loader'),
            ('Sponge Mixin (Fabric fork)', MIXIN.split('+')[0], 'MIT', 'https://github.com/FabricMC/Mixin'),
            ('ASM', ASM, 'BSD-3-Clause', 'https://asm.ow2.io')]
    if p.get('intermediary'):
        url, name, licence, src = INTERMEDIARY[p['intermediary']]
        libs.append(lib(url.format(v=mc)))
        rows.append((name, mc, licence, src))
    mods = []
    for spec in filter(None, p.get('mods', '').split(',')):
        spec = spec.strip()
        if spec.startswith(('https://', 'backports/')):
            local = not spec.startswith('https://')
            data = open(os.path.join(ROOT, spec), 'rb').read() if local else fetch(spec)
            name = urllib.parse.unquote(spec.rsplit('/', 1)[1])
            mods.append({'file': name, 'path' if local else 'url': spec, 'sha512': hashlib.sha512(data).hexdigest()})
            rows.append(OTHER[name])
            print(f'{mc:8} {OTHER[name][0]:18} {OTHER[name][1]:34} {name}')
            continue
        slug, _, want = spec.partition('@')
        project = json.loads(fetch(f'https://api.modrinth.com/v2/project/{slug}'))
        versions = json.loads(fetch(f'https://api.modrinth.com/v2/project/{slug}/version'))
        loaders = {'fabric', 'legacy-fabric'} if p.get('intermediary') != 'ornithe' else {'ornithe'}
        versions = [v for v in versions if loaders & set(v['loaders'])]
        if want:
            found = [v for v in versions if v['version_number'] == want]
        else:
            found = [v for v in versions if mc in v['game_versions']]
            found.sort(key=lambda v: v['date_published'], reverse=True)
        if not found:
            raise SystemExit(f'{slug}: no build for {mc}')
        v = found[0]
        f = next((x for x in v['files'] if x['primary']), v['files'][0])
        mods.append({'file': f['filename'], 'url': f['url'], 'sha512': f['hashes']['sha512']})
        rows.append((NAMES.get(slug, project['title'].split(' (')[0]), v['version_number'], project['license']['id'], project['source_url']))
        print(f'{mc:8} {slug:18} {v["version_number"]:34} {f["filename"]}')
    out = os.path.join(BUNDLE, f'mc{mc}')
    os.makedirs(out, exist_ok=True)
    json.dump({'libs': libs, 'mods': mods}, open(os.path.join(out, 'bundle.json'), 'w'), indent=1)
    with open(os.path.join(out, 'THIRD-PARTY.md'), 'w') as t:
        t.write('# Third-party software inside the Granite server jar\n\n'
                'The following are bundled. Each keeps its own licence. All are unmodified copies, except the ones '
                'marked as Granite\'s: what changed in those is written down at their source.\n\n'
                '| Component | Version | Licence | Source |\n|---|---|---|---|\n'
                + ''.join(f'| {n} | {ver} | {lic} | {s} |\n' for n, ver, lic, s in rows)
                + '\nThe mods are shipped as separate jars and are extracted to `.granite/mods`. To use your '
                  'own version of any of them, put it in `mods/`; Granite then skips its built-in copy.\n')


if __name__ == '__main__':
    for mc in sys.argv[1:]:
        pin(mc)
