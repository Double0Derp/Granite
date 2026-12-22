#!/usr/bin/env python3
"""Builds the download kit for one Minecraft version: the Granite jar, start scripts, README and the benchmark.

  python3 scripts/make_kit.py --mc 1.21.11 --world PATH/TO/world-1.21.11 [--notes notes.txt] [--out DIR]

The jar must already be built (./gradlew build -Pmc=<version>). --world is the saved benchmark world for
that version (not in git: 25-30 MB). --notes is a text file whose contents go under "New in <version>".
"""
import argparse, os, shutil, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, '..')

FLAGS = ('-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 '
         '-XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 '
         '-XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 '
         '-XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 '
         '-XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1')


def wrap(flags, cont, width=100):
    lines, cur = [], ''
    for f in flags.split():
        if cur and len(cur) + len(f) + 1 > width:
            lines.append(cur); cur = ''
        cur = f if not cur else cur + ' ' + f
    lines.append(cur)
    return (' ' + cont + '\n ').join(lines)


def java_regexes(java):
    """Patterns matching `java -version` output for Java <java> or any newer release up to 99."""
    tens, ones = divmod(java, 10)
    pats = [f'{tens}[{ones}-9]'] if ones else [f'{tens}[0-9]']
    if tens < 9:
        pats.append(f'[{tens + 1}-9][0-9]')
    return pats


def props(path):
    out = {}
    for line in open(path, encoding='utf-8'):
        line = line.strip()
        if line and not line.startswith('#') and '=' in line:
            k, v = line.split('=', 1)
            out[k.strip()] = v.strip()
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--mc', required=True)
    ap.add_argument('--world', required=True)
    ap.add_argument('--notes')
    ap.add_argument('--out', default=os.path.join(ROOT, 'build', 'kits'))
    a = ap.parse_args()

    v = props(os.path.join(ROOT, 'versions', f'{a.mc}.properties'))
    version = props(os.path.join(ROOT, 'gradle.properties'))['mod_version']
    java = int(v['java_version'])
    rec = int(v.get('java_recommended', java))
    jar = f'granite-{a.mc}-{version}.jar'
    jar_path = os.path.join(ROOT, 'server', 'build', f'mc{a.mc}', 'libs', jar)
    if not os.path.isfile(jar_path):
        sys.exit(f'{jar_path} is missing: build it with ./gradlew build -Pmc={a.mc}')
    if not os.path.isdir(a.world):
        sys.exit(f'{a.world} is not a folder')
    adoptium = f'https://adoptium.net/temurin/releases/?version={rec}'
    name = f'Granite-{version}-mc{a.mc}'
    kit = os.path.join(a.out, name)
    shutil.rmtree(kit, ignore_errors=True)
    os.makedirs(os.path.join(kit, 'bench'))

    pats = java_regexes(java)
    sh_re = '|'.join(pats)
    with open(os.path.join(kit, 'start.sh'), 'w', newline='\n') as f:
        f.write(f'''#!/bin/sh
# Granite {version} for Minecraft {a.mc}. Needs Java {java} or newer.
MEM=${{MEM:-8G}}
JAVA=${{JAVA:-java}}
"$JAVA" -version 2>&1 | grep -Eq 'version "({sh_re})' || {{ echo "Granite for Minecraft {a.mc} needs Java {java} or newer ({adoptium})"; exit 1; }}
exec "$JAVA" -Xms$MEM -Xmx$MEM {wrap(FLAGS, chr(92))} \\
 -jar {jar} nogui
''')
    os.chmod(os.path.join(kit, 'start.sh'), 0o755)

    find = ' '.join(f'/C:"version \\"{p}"' for p in pats)
    bat = f'''@echo off
setlocal
rem Granite {version} for Minecraft {a.mc}. Needs Java {java} or newer ({adoptium}).
rem Memory for the server. 6G-10G suits most servers; keep it below your free RAM.
set MEM=8G
rem Full path to java.exe if "java" on its own isn't Java {java} or newer.
set JAVA=java

"%JAVA%" -version 2>&1 | findstr /R {find} >nul
if errorlevel 1 (
  echo Granite for Minecraft {a.mc} needs Java {java} or newer. Install it from {adoptium}
  echo or set JAVA in this file to the full path of a Java {java} java.exe.
  pause
  exit /b 1
)

"%JAVA%" -Xms%MEM% -Xmx%MEM% {wrap(FLAGS, '^')} ^
 -jar {jar} nogui
pause
'''
    with open(os.path.join(kit, 'start.bat'), 'w', newline='\r\n') as f:
        f.write(bat)

    notes = open(a.notes, encoding='utf-8').read().strip() if a.notes else ''
    also = f'\n   Java {java} also works, but Granite is faster on Java {rec}.' if rec != java else ''
    title = f'Granite {version} for Minecraft {a.mc}'
    readme = f'''{title}
{'=' * len(title)}

Granite is a Minecraft {a.mc} server that runs Fabric mods and loads worlds faster than vanilla.
It's one jar, and it replaces fabric-server-launch.jar.
''' + (f'''
New in this build
-----------------
{notes}
''' if notes else '') + f'''
Running a server
----------------
1. Install Java {rec}: {adoptium} (choose JDK {rec}, Windows x64, .msi).{also}
2. Make an empty folder and put {jar} and start.bat in it.
   For an existing Fabric {a.mc} server, back up the world, put both files in the server folder and
   remove fabric-server-launch.jar. Your mods/, world/ and server.properties stay as they are.
3. Open start.bat in Notepad and set MEM. 8G is the default; use less than your free RAM.
4. Double-click start.bat. The first start downloads Mojang's server.jar (checked against Mojang's
   published hash) and stops to ask you to accept the EULA: set eula=true in eula.txt and start again.
5. Join at localhost in Minecraft {a.mc}. Friends on other networks need port 25565 (TCP) forwarded.

Built in: Granite Core, Lithium, C2ME, ScalableLux, VMP, FerriteCore and Krypton. To leave one out,
set it to false in granite.properties. Licences: see THIRD-PARTY.md.

Measuring it on your PC
-----------------------
The bench folder holds the same test Granite's published numbers come from, so your results compare
directly. It needs Python 3 (python.org) and Java {rec}.

  cd bench
  python compare.py --java "C:\\Program Files\\Eclipse Adoptium\\jdk-{rec}.0.x-hotspot\\bin\\java.exe" --mem 3G --rounds 3 ^
      --world world-{a.mc} granite=..\\{jar} fabric=fabric-server-launch.jar vanilla=server.jar

- fabric=fabric-server-launch.jar is plain Fabric with no mods, which is what Granite replaces. Get it
  from fabricmc.net/use/server (Minecraft {a.mc}, loader {props(os.path.join(ROOT, 'gradle.properties'))['loader_version']}) and put it in the bench folder.
- vanilla=server.jar is Mojang's plain {a.mc} server: download it from minecraft.net/download/server
  (or the {a.mc} server from the Minecraft launcher's version list) and put it in the bench folder.
  Any number of servers can be listed as NAME=FILE; a file that isn't a .jar runs as a program.
- --mem is the maximum heap, the same for every Java server. Close games and browsers while it runs.
- Each run takes 1-2 minutes; 3 rounds of 2 tests for 3 servers is about 20-35 minutes.
- Results print as a table at the end and are saved in bench\\results.jsonl. Send that file back.

What it measures: time to start, time until all 1,024 chunks are loaded (load: a saved world with about
25,000 entities; gen: a brand-new world, seed 12345), the median tick time once everything is loaded,
and the most memory the server held.

Known limits
------------
- Beta. Keep backups.
- Minecraft {a.mc} only. Granite builds for other versions are separate downloads.
- Granite starts more slowly than vanilla, because Fabric applies its changes while the server starts.
- Stopping a server with many entities can take several seconds.

granitelauncher.com  -  github.com/Double0Derp/Granite
NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
'''
    with open(os.path.join(kit, 'README.txt'), 'w', newline='\r\n') as f:
        f.write(readme)

    shutil.copy2(jar_path, kit)
    shutil.copy2(os.path.join(ROOT, 'server', 'bundle', f'mc{a.mc}', 'THIRD-PARTY.md'), kit)
    for f in ('compare.py', 'server.properties'):
        shutil.copy2(os.path.join(ROOT, 'bench', f), os.path.join(kit, 'bench'))
    shutil.copytree(a.world, os.path.join(kit, 'bench', f'world-{a.mc}'),
                    ignore=shutil.ignore_patterns('session.lock'))

    z = os.path.join(a.out, name + '.zip')
    with zipfile.ZipFile(z, 'w', zipfile.ZIP_DEFLATED) as out:
        for dirpath, _, files in os.walk(kit):
            for fn in sorted(files):
                p = os.path.join(dirpath, fn)
                info = zipfile.ZipInfo.from_file(p, os.path.join(name, os.path.relpath(p, kit)))
                info.compress_type = zipfile.ZIP_DEFLATED
                with open(p, 'rb') as src:
                    out.writestr(info, src.read())
    print(z, round(os.path.getsize(z) / 1e6, 1), 'MB')


main()
