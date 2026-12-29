#!/usr/bin/env python3
"""Downloads the third-party jars Granite bundles (pinned in server/bundle/bundle.json) and checks their hashes.

  python3 scripts/fetch_bundle.py [--mc 26.4]          fills server/bundle/mc<version>/libs and .../mods
  python3 scripts/fetch_bundle.py --launcher DIR       also copies the client-side mods into DIR (the launcher's resources/mods)
"""
import hashlib, json, os, shutil, sys, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
MC = sys.argv[sys.argv.index('--mc') + 1] if '--mc' in sys.argv else '26.4'
BUNDLE = os.path.join(HERE, '..', 'server', 'bundle', 'mc' + MC)
LAUNCHER_MODS = ('lithium', 'c2me', 'ferritecore', 'krypton', 'ScalableLux')  # VMP is server-only


def fetch(entry, dest):
    path = os.path.join(dest, entry['file'])
    algo = 'sha512' if 'sha512' in entry else 'sha256'
    if os.path.exists(path) and hashlib.new(algo, open(path, 'rb').read()).hexdigest() == entry[algo]:
        return path
    if 'path' in entry:  # one of Granite's own ports
        data = open(os.path.join(HERE, '..', entry['path']), 'rb').read()
    else:
        req = urllib.request.Request(entry['url'], headers={'User-Agent': 'granite-build'})
        data = urllib.request.urlopen(req, timeout=120).read()
    if hashlib.new(algo, data).hexdigest() != entry[algo]:
        sys.exit(f'Hash mismatch for {entry["file"]}')
    os.makedirs(dest, exist_ok=True)
    with open(path, 'wb') as f:
        f.write(data)
    print('downloaded', entry['file'])
    return path


def main():
    spec = json.load(open(os.path.join(BUNDLE, 'bundle.json')))
    for lib in spec['libs']:
        fetch(lib, os.path.join(BUNDLE, 'libs'))
    mods = [fetch(m, os.path.join(BUNDLE, 'mods')) for m in spec['mods']]
    if '--launcher' in sys.argv:
        out = sys.argv[sys.argv.index('--launcher') + 1]
        os.makedirs(out, exist_ok=True)
        for m in mods:
            if os.path.basename(m).startswith(LAUNCHER_MODS):
                shutil.copy(m, out)


main()
