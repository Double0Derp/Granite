'use strict';
// Hosts Granite servers from the launcher: create, configure, start, stop, console, port opening.
const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');
const EventEmitter = require('events');
const upnp = require('./upnp');

const DEFAULT_PROPS = {
  motd: 'A Granite server',
  'server-port': '25565',
  gamemode: 'survival',
  difficulty: 'normal',
  'max-players': '10',
  'online-mode': 'true',
  pvp: 'true',
  'view-distance': '10',
  'simulation-distance': '10',
  'white-list': 'false',
};

function safeName(name) {
  const s = String(name || '').trim().replace(/[^A-Za-z0-9 _-]/g, '').slice(0, 40);
  if (!s) throw new Error('Give the server a name using letters, numbers, spaces, - or _');
  return s;
}

function readProps(file) {
  const out = {};
  if (!fs.existsSync(file)) return out;
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    if (!line || line.startsWith('#')) continue;
    const i = line.indexOf('=');
    if (i > 0) out[line.slice(0, i)] = line.slice(i + 1);
  }
  return out;
}

function writeProps(file, props) {
  // Keep keys that already exist, update the given ones.
  const cur = readProps(file);
  Object.assign(cur, props);
  const body = '#Minecraft server properties (edited by Granite Launcher)\n'
    + Object.entries(cur).map(([k, v]) => `${k}=${String(v).replace(/[\r\n]/g, ' ')}`).join('\n') + '\n';
  fs.writeFileSync(file, body);
}

class ServerHost extends EventEmitter {
  /** root: launcher data folder; serverJar: bundled Granite server jar. */
  constructor(root, serverJar) {
    super();
    this.root = path.join(root, 'servers');
    this.serverJar = serverJar;
    this.running = new Map(); // name -> { child, mapping, state, log[] }
    fs.mkdirSync(this.root, { recursive: true });
  }

  dir(name) { return path.join(this.root, safeName(name)); }

  list() {
    return fs.readdirSync(this.root, { withFileTypes: true }).filter((d) => d.isDirectory()).map((d) => {
      const props = readProps(path.join(this.root, d.name, 'server.properties'));
      const meta = this.meta(d.name);
      const r = this.running.get(d.name);
      return {
        name: d.name, motd: props.motd, port: Number(props['server-port'] || 25565), gamemode: props.gamemode,
        difficulty: props.difficulty, maxPlayers: Number(props['max-players'] || 10), memoryMb: meta.memoryMb,
        openPort: meta.openPort, state: r ? r.state : 'stopped', address: r ? r.address : null,
        eulaAccepted: /eula=true/.test(fs.existsSync(path.join(this.root, d.name, 'eula.txt')) ? fs.readFileSync(path.join(this.root, d.name, 'eula.txt'), 'utf8') : ''),
      };
    });
  }

  meta(name) {
    try { return JSON.parse(fs.readFileSync(path.join(this.dir(name), 'granite-launcher.json'), 'utf8')); } catch (e) { return { memoryMb: 4096, openPort: true }; }
  }

  saveMeta(name, meta) {
    fs.writeFileSync(path.join(this.dir(name), 'granite-launcher.json'), JSON.stringify(Object.assign(this.meta(name), meta), null, 2));
  }

  /** Creates a server folder. settings: { motd, gamemode, difficulty, maxPlayers, port, seed, memoryMb, openPort } */
  create(name, settings = {}) {
    const n = safeName(name);
    const d = path.join(this.root, n);
    if (fs.existsSync(d)) throw new Error(`A server called "${n}" already exists`);
    fs.mkdirSync(d, { recursive: true });
    writeProps(path.join(d, 'server.properties'), Object.assign({}, DEFAULT_PROPS, this.propsFrom(settings)));
    fs.writeFileSync(path.join(d, 'granite-launcher.json'), JSON.stringify({ memoryMb: settings.memoryMb || 4096, openPort: settings.openPort !== false }, null, 2));
    return n;
  }

  propsFrom(s) {
    const p = {};
    if (s.motd != null) p.motd = s.motd;
    if (s.gamemode) p.gamemode = s.gamemode;
    if (s.difficulty) p.difficulty = s.difficulty;
    if (s.maxPlayers) p['max-players'] = String(Math.max(1, Math.min(200, Number(s.maxPlayers))));
    if (s.port) p['server-port'] = String(Number(s.port));
    if (s.seed != null && s.seed !== '') p['level-seed'] = s.seed;
    return p;
  }

  update(name, settings) {
    const n = safeName(name);
    if (this.running.has(n)) throw new Error('Stop the server before changing its settings');
    writeProps(path.join(this.dir(n), 'server.properties'), this.propsFrom(settings));
    const meta = {};
    if (settings.memoryMb) meta.memoryMb = Number(settings.memoryMb);
    if (settings.openPort != null) meta.openPort = !!settings.openPort;
    this.saveMeta(n, meta);
  }

  /** The player must accept Mojang's EULA themselves; the launcher only records their answer. */
  acceptEula(name) {
    fs.writeFileSync(path.join(this.dir(name), 'eula.txt'),
      `#Accepted in Granite Launcher on ${new Date().toISOString()} (https://aka.ms/MinecraftEULA)\neula=true\n`);
  }

  async start(name, java) {
    const n = safeName(name);
    if (this.running.has(n)) throw new Error('This server is already running');
    const d = this.dir(n);
    if (!/eula=true/.test(fs.existsSync(path.join(d, 'eula.txt')) ? fs.readFileSync(path.join(d, 'eula.txt'), 'utf8') : '')) {
      throw new Error('Accept the Minecraft EULA first');
    }
    const props = readProps(path.join(d, 'server.properties'));
    const port = Number(props['server-port'] || 25565);
    for (const [other, r] of this.running) {
      if (r.port === port) throw new Error(`"${other}" is already running on port ${port}`);
    }
    // Always run the Granite version that came with this launcher.
    fs.copyFileSync(this.serverJar, path.join(d, 'granite-server.jar'));
    const meta = this.meta(n);
    const mem = Math.max(1024, Number(meta.memoryMb) || 4096);
    const javaCmd = java.replace(/javaw\.exe$/i, 'java.exe');
    const child = spawn(javaCmd, [`-Xms${mem}M`, `-Xmx${mem}M`, '-XX:+UseG1GC', '-XX:+UseCompactObjectHeaders',
      '--enable-native-access=ALL-UNNAMED', '--sun-misc-unsafe-memory-access=allow', '-jar', 'granite-server.jar', 'nogui'],
    { cwd: d, stdio: ['pipe', 'pipe', 'pipe'], windowsHide: true });
    const r = { child, state: 'starting', port, log: [], mapping: null, address: null };
    this.running.set(n, r);
    const push = (line) => {
      r.log.push(line); if (r.log.length > 2000) r.log.shift();
      this.emit('line', n, line);
      if (r.state === 'starting' && /Done \(/.test(line)) this.onReady(n, r, meta).catch(() => {});
    };
    for (const s of [child.stdout, child.stderr]) {
      let buf = '';
      s.on('data', (data) => { buf += data.toString(); const ls = buf.split(/\r?\n/); buf = ls.pop(); ls.forEach(push); });
    }
    child.on('exit', async (code) => {
      if (r.mapping) await r.mapping.close();
      this.running.delete(n);
      this.emit('state', n, 'stopped', { code });
    });
    child.on('error', (e) => push(`[Granite Launcher] Could not start Java: ${e.message}`));
    this.emit('state', n, 'starting', {});
  }

  async onReady(n, r, meta) {
    r.state = 'running';
    r.address = { lan: `${upnp.localAddressFor()}:${r.port}`, public: null, warning: null };
    this.emit('state', n, 'running', { address: r.address });
    if (!meta.openPort) return;
    this.emit('line', n, '[Granite Launcher] Asking your router to open port ' + r.port + '...');
    try {
      r.mapping = await upnp.openPort(r.port, `Granite: ${n}`);
      if (!this.running.has(n)) { await r.mapping.close(); return; }
      r.address.public = r.mapping.externalIp ? `${r.mapping.externalIp}${r.port === 25565 ? '' : ':' + r.port}` : null;
      r.address.warning = r.mapping.warning;
      this.emit('line', n, `[Granite Launcher] Port ${r.port} is open. Friends can join at ${r.address.public || '(unknown address)'}`);
    } catch (e) {
      r.address.warning = `Couldn't open the port automatically: ${e.message}`;
      this.emit('line', n, `[Granite Launcher] ${r.address.warning}`);
    }
    this.emit('state', n, 'running', { address: r.address });
  }

  command(name, cmd) {
    const r = this.running.get(safeName(name));
    if (!r) throw new Error('The server is not running');
    r.child.stdin.write(String(cmd).replace(/[\r\n]/g, ' ') + '\n');
  }

  /** Saves and stops; kills it if it hasn't stopped after 60 seconds. */
  stop(name) {
    const n = safeName(name);
    const r = this.running.get(n);
    if (!r) return Promise.resolve();
    r.state = 'stopping';
    this.emit('state', n, 'stopping', {});
    return new Promise((resolve) => {
      const t = setTimeout(() => r.child.kill('SIGKILL'), 60000);
      r.child.once('exit', () => { clearTimeout(t); resolve(); });
      try { r.child.stdin.write('stop\n'); } catch (e) { r.child.kill(); }
    });
  }

  stopAll() { return Promise.all([...this.running.keys()].map((n) => this.stop(n))); }

  logOf(name) { const r = this.running.get(safeName(name)); return r ? r.log.slice() : []; }

  /** Deletes a stopped server and its world. */
  remove(name) {
    const n = safeName(name);
    if (this.running.has(n)) throw new Error('Stop the server first');
    fs.rmSync(this.dir(n), { recursive: true, force: true });
  }
}

module.exports = { ServerHost, readProps, writeProps, safeName };
