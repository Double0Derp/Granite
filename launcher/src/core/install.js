'use strict';
// Installs everything needed to play: Mojang's Java runtime, the Minecraft client, Fabric Loader and the Granite mods.
const fs = require('fs');
const path = require('path');
const os = require('os');
const net = require('./net');

const MC_VERSION = '26.4';
const FABRIC_LOADER = '0.20.1';
const VERSION_MANIFEST = 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json';
const RUNTIME_MANIFEST = 'https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json';
const RESOURCES = 'https://resources.download.minecraft.net';

function osName() {
  return process.platform === 'win32' ? 'windows' : process.platform === 'darwin' ? 'osx' : 'linux';
}

function runtimePlatform() {
  const arm = process.arch === 'arm64';
  if (process.platform === 'win32') return arm ? 'windows-arm64' : 'windows-x64';
  if (process.platform === 'darwin') return arm ? 'mac-os-arm64' : 'mac-os';
  return 'linux';
}

/** Mojang's library/argument rule check. features: { is_demo_user, has_custom_resolution, ... } */
function rulesAllow(rules, features = {}) {
  if (!rules || !rules.length) return true;
  let allowed = false;
  for (const r of rules) {
    let match = true;
    if (r.os) {
      if (r.os.name && r.os.name !== osName()) match = false;
      if (r.os.arch && !(r.os.arch === 'x86' ? process.arch === 'ia32' : r.os.arch === process.arch)) match = false;
      if (r.os.version && !new RegExp(r.os.version).test(os.release())) match = false;
    }
    if (r.features) {
      for (const [k, v] of Object.entries(r.features)) if (!!features[k] !== v) match = false;
    }
    if (match) allowed = r.action === 'allow';
  }
  return allowed;
}

/** Maven coordinate -> relative path (group:artifact:version[:classifier][@ext]). */
function mavenPath(name) {
  let [coord, ext] = name.split('@');
  ext = ext || 'jar';
  const [group, artifact, version, classifier] = coord.split(':');
  const file = `${artifact}-${version}${classifier ? '-' + classifier : ''}.${ext}`;
  return [...group.split('.'), artifact, version, file].join('/');
}

class Installer {
  /** root: launcher data folder. onProgress({ stage, done, total, text }) */
  constructor(root, resourcesDir, onProgress = () => {}) {
    this.root = root;
    this.resources = resourcesDir;
    this.progress = onProgress;
    this.dirs = {
      libraries: path.join(root, 'libraries'),
      assets: path.join(root, 'assets'),
      versions: path.join(root, 'versions'),
      runtime: path.join(root, 'runtime'),
      cache: path.join(root, 'cache'),
    };
  }

  async cachedJson(url, name, expectSha1) {
    const file = path.join(this.dirs.cache, name);
    try {
      if (expectSha1) {
        await net.download(url, file, { sha1: expectSha1 });
      } else {
        const j = await net.getJson(url);
        await fs.promises.mkdir(path.dirname(file), { recursive: true });
        await fs.promises.writeFile(file, JSON.stringify(j));
        return j;
      }
    } catch (e) {
      if (!fs.existsSync(file)) throw e; // offline and nothing cached
    }
    return JSON.parse(await fs.promises.readFile(file, 'utf8'));
  }

  async versionJson() {
    const manifest = await this.cachedJson(VERSION_MANIFEST, 'version_manifest_v2.json');
    const entry = manifest.versions.find((v) => v.id === MC_VERSION);
    if (!entry) throw new Error(`Minecraft ${MC_VERSION} is not in Mojang's version list`);
    return this.cachedJson(entry.url, `${MC_VERSION}.json`, entry.sha1);
  }

  async fabricProfile() {
    const url = `https://meta.fabricmc.net/v2/versions/loader/${MC_VERSION}/${FABRIC_LOADER}/profile/json`;
    return this.cachedJson(url, `fabric-${MC_VERSION}-${FABRIC_LOADER}.json`);
  }

  /** Java runtime from Mojang (same one the official launcher uses). Returns path to the java executable. */
  async installJava(component) {
    const plat = runtimePlatform();
    const all = await this.cachedJson(RUNTIME_MANIFEST, 'java-runtime-all.json');
    const list = all[plat] && all[plat][component];
    if (!list || !list.length) throw new Error(`Mojang has no ${component} Java runtime for ${plat}`);
    const info = list[0];
    const dir = path.join(this.dirs.runtime, component);
    const stamp = path.join(dir, '.version');
    const javaBin = process.platform === 'win32' ? path.join(dir, 'bin', 'javaw.exe')
      : process.platform === 'darwin' ? path.join(dir, 'jre.bundle', 'Contents', 'Home', 'bin', 'java')
        : path.join(dir, 'bin', 'java');
    if (fs.existsSync(stamp) && fs.readFileSync(stamp, 'utf8') === info.version.name && fs.existsSync(javaBin)) return javaBin;

    const files = await this.cachedJson(info.manifest.url, `runtime-${component}-${plat}.json`, info.manifest.sha1);
    const entries = Object.entries(files.files);
    for (const [rel, f] of entries) if (f.type === 'directory') await fs.promises.mkdir(path.join(dir, rel), { recursive: true });
    const toGet = entries.filter(([, f]) => f.type === 'file');
    await net.pool(toGet, 12, async ([rel, f]) => {
      const target = path.join(dir, rel);
      await net.download(f.downloads.raw.url, target, { sha1: f.downloads.raw.sha1, size: f.downloads.raw.size });
      if (f.executable && process.platform !== 'win32') await fs.promises.chmod(target, 0o755);
    }, (d, t) => this.progress({ stage: 'java', done: d, total: t, text: 'Downloading Java' }));
    if (process.platform !== 'win32') {
      for (const [rel, f] of entries) {
        if (f.type !== 'link') continue;
        const target = path.join(dir, rel);
        try { await fs.promises.unlink(target); } catch (e) { /* new */ }
        await fs.promises.symlink(f.target, target);
      }
    }
    await fs.promises.writeFile(stamp, info.version.name);
    return javaBin;
  }

  /** Vanilla client jar, libraries, assets and log config. Returns install info for launching. */
  async installMinecraft() {
    const v = await this.versionJson();
    const fab = await this.fabricProfile();
    const jobs = [];

    const clientJar = path.join(this.dirs.versions, v.id, `${v.id}.jar`);
    jobs.push({ url: v.downloads.client.url, file: clientJar, sha1: v.downloads.client.sha1, size: v.downloads.client.size });

    // Libraries: Fabric's replace vanilla ones with the same group:artifact (e.g. ASM).
    const byKey = new Map();
    const keyOf = (name) => { const p = name.split(':'); return `${p[0]}:${p[1]}${p[3] ? ':' + p[3] : ''}`; };
    for (const lib of v.libraries) {
      if (!rulesAllow(lib.rules)) continue;
      const art = lib.downloads && lib.downloads.artifact;
      if (!art) continue;
      byKey.set(keyOf(lib.name), { name: lib.name, file: path.join(this.dirs.libraries, art.path), url: art.url, sha1: art.sha1, size: art.size });
    }
    for (const lib of fab.libraries) {
      const rel = mavenPath(lib.name);
      const base = (lib.url || 'https://maven.fabricmc.net/').replace(/\/?$/, '/');
      byKey.set(keyOf(lib.name), { name: lib.name, file: path.join(this.dirs.libraries, rel), url: base + rel, sha1: lib.sha1, size: lib.size });
    }
    const libs = [...byKey.values()];
    for (const l of libs) jobs.push(l);

    // Assets
    const indexFile = path.join(this.dirs.assets, 'indexes', `${v.assetIndex.id}.json`);
    await net.download(v.assetIndex.url, indexFile, { sha1: v.assetIndex.sha1 });
    const index = JSON.parse(await fs.promises.readFile(indexFile, 'utf8'));
    for (const o of Object.values(index.objects)) {
      const rel = `${o.hash.slice(0, 2)}/${o.hash}`;
      jobs.push({ url: `${RESOURCES}/${rel}`, file: path.join(this.dirs.assets, 'objects', rel), sha1: o.hash, size: o.size });
    }

    let logConfig = null;
    if (v.logging && v.logging.client) {
      const lf = v.logging.client.file;
      logConfig = { file: path.join(this.dirs.assets, 'log_configs', lf.id), argument: v.logging.client.argument };
      jobs.push({ url: lf.url, file: logConfig.file, sha1: lf.sha1 });
    }

    await net.pool(jobs, 16, (j) => net.download(j.url, j.file, { sha1: j.sha1, size: j.size }),
      (d, t) => this.progress({ stage: 'game', done: d, total: t, text: 'Downloading Minecraft' }));

    return { version: v, fabric: fab, clientJar, libraries: libs.map((l) => l.file), logConfig };
  }

  /** Copies Granite's built-in mods into an instance, replacing older Granite copies but never touching other mods. */
  async installMods(instanceDir) {
    const modsDir = path.join(instanceDir, 'mods');
    await fs.promises.mkdir(modsDir, { recursive: true });
    const src = path.join(this.resources, 'mods');
    const bundled = (await fs.promises.readdir(src)).filter((f) => f.endsWith('.jar'));
    const markerFile = path.join(instanceDir, '.granite-mods.json');
    let previous = [];
    try { previous = JSON.parse(await fs.promises.readFile(markerFile, 'utf8')); } catch (e) { /* first time */ }
    for (const old of previous) {
      if (!bundled.includes(old)) { try { await fs.promises.unlink(path.join(modsDir, old)); } catch (e) { /* gone */ } }
    }
    for (const f of bundled) {
      const dst = path.join(modsDir, f);
      if (!fs.existsSync(dst)) await fs.promises.copyFile(path.join(src, f), dst);
    }
    await fs.promises.writeFile(markerFile, JSON.stringify(bundled));
  }

  async installAll(instanceDir) {
    this.progress({ stage: 'meta', done: 0, total: 1, text: 'Checking versions' });
    const v = await this.versionJson();
    const java = await this.installJava(v.javaVersion.component);
    const mc = await this.installMinecraft();
    await this.installMods(instanceDir);
    this.progress({ stage: 'done', done: 1, total: 1, text: 'Ready' });
    return Object.assign(mc, { java });
  }
}

module.exports = { Installer, rulesAllow, mavenPath, osName, MC_VERSION, FABRIC_LOADER };
