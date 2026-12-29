"""Puts Lithium's release for Minecraft 1.16.1 into a jar that also runs on 1.16: only the version it asks for changes, no code.
Usage: python3 lithium-1.16.py  (writes the jar next to this file; source: github.com/CaffeineMC/lithium-fabric, tag mc1.16.1-0.5.1)"""
import hashlib, io, json, os, urllib.request, zipfile
URL = 'https://github.com/CaffeineMC/lithium-fabric/releases/download/mc1.16.1-0.5.1/lithium-fabric-mc1.16.1-0.5.1.jar'
VERSION = 'mc1.16-0.5.1+granite.1'
old = zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(URL, timeout=60).read()))
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), f'lithium-fabric-{VERSION}.jar')
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as new:
    for info in old.infolist():
        data = old.read(info)
        if info.filename == 'fabric.mod.json':
            mod = json.loads(data)
            mod['version'] = VERSION
            mod['description'] = mod.get('description', '') + ' (Changed by Granite: allowed on Minecraft 1.16; code as released for 1.16.1.)'
            mod['depends']['minecraft'] = '1.16'
            data = json.dumps(mod, indent=2).encode()
        new.writestr(zipfile.ZipInfo(info.filename, info.date_time), data, zipfile.ZIP_DEFLATED)
print(out, hashlib.sha256(open(out, 'rb').read()).hexdigest())
