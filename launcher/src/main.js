'use strict';
const { app, BrowserWindow, ipcMain, shell, safeStorage, clipboard, dialog } = require('electron');
const fs = require('fs');
const path = require('path');
const os = require('os');
const auth = require('./core/auth');
const { Installer, MC_VERSION } = require('./core/install');
const { launch } = require('./core/launch');
const { ServerHost } = require('./core/server');

const ROOT = path.join(app.getPath('userData'), 'data');
const RES = app.isPackaged ? path.join(process.resourcesPath, 'granite') : path.join(__dirname, '..', 'resources');
const INSTANCE = path.join(ROOT, 'instances', 'granite');
fs.mkdirSync(ROOT, { recursive: true });

let win = null;
let game = null;           // running client process
let signInCancel = false;
let installing = null;     // promise while installing
const host = new ServerHost(ROOT, path.join(RES, 'server', 'granite-server.jar'));

// ------------------------------------------------------------ settings and account storage
const SETTINGS = path.join(ROOT, 'settings.json');
const ACCOUNT = path.join(ROOT, 'account.bin');
const totalMb = Math.floor(os.totalmem() / 1048576);
const defaults = { clientId: '', gameMemoryMb: Math.min(6144, Math.max(2048, Math.floor(totalMb / 4 / 512) * 512)) };

function settings() {
  try { return Object.assign({}, defaults, JSON.parse(fs.readFileSync(SETTINGS, 'utf8'))); } catch (e) { return Object.assign({}, defaults); }
}
function saveSettings(s) {
  const cur = settings();
  if (typeof s.clientId === 'string') cur.clientId = s.clientId.trim();
  if (s.gameMemoryMb) cur.gameMemoryMb = Math.max(1024, Math.min(totalMb - 1024, Number(s.gameMemoryMb)));
  fs.writeFileSync(SETTINGS, JSON.stringify(cur, null, 2));
  return cur;
}

let memoryAccount = null; // used when the OS has no secure storage
function loadAccount() {
  if (memoryAccount) return memoryAccount;
  try {
    if (!safeStorage.isEncryptionAvailable()) return null;
    return JSON.parse(safeStorage.decryptString(fs.readFileSync(ACCOUNT)));
  } catch (e) { return null; }
}
function saveAccount(a) {
  if (!a) { memoryAccount = null; try { fs.unlinkSync(ACCOUNT); } catch (e) { /* none */ } return; }
  if (safeStorage.isEncryptionAvailable()) {
    fs.writeFileSync(ACCOUNT, safeStorage.encryptString(JSON.stringify(a)), { mode: 0o600 });
    memoryAccount = null;
  } else {
    memoryAccount = a; // not saved to disk without OS encryption: sign in again next time
  }
}
function publicAccount() {
  const a = loadAccount();
  return a && a.mc ? { name: a.mc.name, uuid: a.mc.uuid, remembered: safeStorage.isEncryptionAvailable() } : null;
}

const send = (ch, ...args) => { if (win && !win.isDestroyed()) win.webContents.send(ch, ...args); };

// ------------------------------------------------------------ install + play
function installer() {
  return new Installer(ROOT, RES, (p) => send('progress', p));
}

async function ensureInstalled() {
  if (!installing) installing = installer().installAll(INSTANCE).finally(() => { installing = null; });
  return installing;
}

async function play(joinServer) {
  if (game) throw new Error('Minecraft is already running');
  const s = settings();
  let acc = loadAccount();
  if (!acc) throw new Error('Sign in first');
  send('progress', { stage: 'auth', done: 0, total: 1, text: 'Checking your sign-in' });
  acc = await auth.refreshSession(s.clientId, acc);
  saveAccount(acc);
  const inst = await ensureInstalled();
  send('progress', { stage: 'launch', done: 1, total: 1, text: 'Starting Minecraft' });
  const logLines = [];
  game = launch(inst, acc.mc, {
    gameDir: INSTANCE, root: ROOT, memoryMb: s.gameMemoryMb, joinServer, launcherVersion: app.getVersion(),
  }, (l) => { logLines.push(l); if (logLines.length > 400) logLines.shift(); });
  send('game', { running: true });
  game.on('exit', (code) => {
    game = null;
    send('game', { running: false, code, crashed: code !== 0, tail: code !== 0 ? logLines.slice(-40) : [] });
  });
}

// ------------------------------------------------------------ window
function createWindow() {
  win = new BrowserWindow({
    width: 1100, height: 720, minWidth: 900, minHeight: 600, backgroundColor: '#15171a', show: false,
    title: 'Granite Launcher', icon: path.join(__dirname, '..', 'build', 'icon-256.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.setMenuBarVisibility(false);
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.once('ready-to-show', () => win.show());
  if (process.env.GRANITE_SCREENSHOT_DIR) devScreenshots(process.env.GRANITE_SCREENSHOT_DIR);
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e) => e.preventDefault());
}

// Developer-only: saves a screenshot of each page (used by the build checks, never in normal use).
function devScreenshots(dir) {
  const shot = async (name, js) => {
    if (js) await win.webContents.executeJavaScript(`(async () => { ${js} })()`).catch((e) => console.error("step", name, e.message));
    await new Promise((r) => setTimeout(r, 700));
    fs.writeFileSync(path.join(dir, `${name}.png`), (await win.webContents.capturePage()).toPNG());
  };
  win.webContents.once('did-finish-load', async () => {
    await new Promise((r) => setTimeout(r, 1500));
    for (const [name, js] of JSON.parse(process.env.GRANITE_SCREENSHOT_STEPS || '[]')) await shot(name, js);
    app.quit();
  });
}

const EXTERNAL_OK = /^https:\/\/(www\.)?(microsoft\.com|aka\.ms|minecraft\.net|xbox\.com|portal\.azure\.com|learn\.microsoft\.com|help\.minecraft\.net)(\/|$)/;

function handle(ch, fn) {
  ipcMain.handle(ch, async (e, ...args) => {
    try { return { ok: true, value: await fn(...args) }; } catch (err) { return { ok: false, error: err.message, code: err.code }; }
  });
}

handle('state', () => ({
  settings: settings(), account: publicAccount(), gameRunning: !!game, servers: host.list(),
  mcVersion: MC_VERSION, version: app.getVersion(), totalMb, platform: process.platform,
}));
handle('settings:save', (s) => saveSettings(s));
handle('auth:start', async () => {
  const s = settings();
  signInCancel = false;
  const dc = await auth.startDeviceCode(s.clientId);
  (async () => {
    try {
      const ms = await auth.pollDeviceCode(s.clientId, dc, () => signInCancel);
      const mc = await auth.minecraftFromMicrosoft(ms.access_token);
      saveAccount({ refreshToken: ms.refresh_token, mc });
      send('auth', { ok: true, account: publicAccount() });
    } catch (e) {
      send('auth', { ok: false, error: e.message, code: e.code });
    }
  })();
  return { userCode: dc.userCode, verificationUri: dc.verificationUri, expiresIn: dc.expiresIn };
});
handle('auth:cancel', () => { signInCancel = true; });
handle('auth:signout', () => { saveAccount(null); });
handle('play', (joinServer) => play(joinServer));
handle('install', () => ensureInstalled().then(() => true));
handle('copy', (text) => clipboard.writeText(String(text)));
handle('open:url', (url) => { if (EXTERNAL_OK.test(url)) return shell.openExternal(url); throw new Error('Blocked link'); });
handle('open:folder', (which, name) => {
  const p = which === 'game' ? INSTANCE : which === 'mods' ? path.join(INSTANCE, 'mods') : which === 'server' ? host.dir(name) : ROOT;
  fs.mkdirSync(p, { recursive: true });
  return shell.openPath(p);
});

handle('servers:list', () => host.list());
handle('servers:create', (name, s) => host.create(name, s));
handle('servers:update', (name, s) => host.update(name, s));
handle('servers:eula', (name) => host.acceptEula(name));
handle('servers:start', async (name) => {
  const inst = await ensureInstalled();
  await host.start(name, inst.java);
});
handle('servers:stop', (name) => host.stop(name));
handle('servers:command', (name, cmd) => host.command(name, cmd));
handle('servers:log', (name) => host.logOf(name));
handle('servers:remove', async (name) => {
  const r = await dialog.showMessageBox(win, {
    type: 'warning', buttons: ['Delete', 'Cancel'], defaultId: 1, cancelId: 1,
    message: `Delete "${name}" and its world?`, detail: 'This can\'t be undone.',
  });
  if (r.response === 0) host.remove(name);
  return r.response === 0;
});
host.on('line', (n, l) => send('server:line', n, l));
host.on('state', (n, st, info) => send('server:state', n, st, info));

// ------------------------------------------------------------ lifecycle
if (!app.requestSingleInstanceLock()) app.quit();
app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
app.whenReady().then(createWindow);
app.on('window-all-closed', () => app.quit());

let quitting = false;
app.on('before-quit', (e) => {
  if (quitting || host.running.size === 0) return;
  e.preventDefault();
  quitting = true;
  send('quitting', {});
  host.stopAll().finally(() => app.quit()); // saves the world and closes router ports first
});
