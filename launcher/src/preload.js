'use strict';
const { contextBridge, ipcRenderer } = require('electron');

const call = async (ch, ...args) => {
  const r = await ipcRenderer.invoke(ch, ...args);
  if (!r.ok) { const e = new Error(r.error); e.code = r.code; throw e; }
  return r.value;
};
const on = (ch) => (fn) => ipcRenderer.on(ch, (e, ...a) => fn(...a));

contextBridge.exposeInMainWorld('granite', {
  state: () => call('state'),
  saveSettings: (s) => call('settings:save', s),
  signIn: () => call('auth:start'),
  cancelSignIn: () => call('auth:cancel'),
  signOut: () => call('auth:signout'),
  play: (join) => call('play', join || null),
  copy: (t) => call('copy', t),
  openUrl: (u) => call('open:url', u),
  openFolder: (which, name) => call('open:folder', which, name),
  servers: {
    list: () => call('servers:list'),
    create: (n, s) => call('servers:create', n, s),
    update: (n, s) => call('servers:update', n, s),
    acceptEula: (n) => call('servers:eula', n),
    start: (n) => call('servers:start', n),
    stop: (n) => call('servers:stop', n),
    command: (n, c) => call('servers:command', n, c),
    log: (n) => call('servers:log', n),
    remove: (n) => call('servers:remove', n),
  },
  onProgress: on('progress'),
  onAuth: on('auth'),
  onGame: on('game'),
  onServerLine: on('server:line'),
  onServerState: on('server:state'),
  onQuitting: on('quitting'),
});
