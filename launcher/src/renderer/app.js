'use strict';
/* global granite */
const $ = (s) => document.querySelector(s);
const el = (tag, attrs = {}, ...kids) => {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === 'class') e.className = v; else if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (v != null) e.setAttribute(k, v);
  }
  for (const k of kids.flat()) if (k != null) e.append(k.nodeType ? k : document.createTextNode(String(k)));
  return e;
};

let state = null;
let selected = null;
const consoles = new Map(); // server -> lines
let eulaFor = null;

function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.remove('hidden');
  clearTimeout(toast.t); toast.t = setTimeout(() => t.classList.add('hidden'), 2600);
}
const fmtMb = (mb) => (mb >= 1024 ? `${(mb / 1024).toFixed(mb % 1024 ? 1 : 0)} GB` : `${mb} MB`);

// ---------------------------------------------------------------- navigation
document.querySelectorAll('.nav').forEach((b) => b.addEventListener('click', () => {
  document.querySelectorAll('.nav').forEach((x) => x.classList.toggle('on', x === b));
  document.querySelectorAll('.page').forEach((p) => p.classList.toggle('on', p.id === `page-${b.dataset.page}`));
}));
document.addEventListener('click', (e) => {
  const u = e.target.closest('[data-url]');
  if (u) granite.openUrl(u.dataset.url).catch((err) => toast(err.message));
});

// ---------------------------------------------------------------- account
function renderWho() {
  const w = $('#who'); w.textContent = '';
  if (state.account) {
    w.append(el('div', { class: 'muted small' }, 'Signed in as'), el('div', { class: 'name' }, state.account.name));
    if (!state.account.remembered) w.append(el('div', { class: 'muted small' }, 'Not remembered: this computer has no secure storage.'));
    w.append(el('button', { class: 'btn ghost small', onclick: async () => { await granite.signOut(); await refresh(); } }, 'Sign out'));
  } else {
    w.append(el('div', { class: 'muted small' }, 'Not signed in'), el('button', { class: 'btn small', onclick: signIn }, 'Sign in'));
  }
  $('#play-btn').textContent = state.gameRunning ? 'Running…' : state.account ? 'Play' : 'Sign in to play';
  $('#play-btn').disabled = state.gameRunning;
}

async function signIn() {
  if (!state.settings.clientId) {
    document.querySelector('[data-page=settings]').click();
    toast('Add your Azure app ID first');
    $('#client-id').focus();
    return;
  }
  try {
    const dc = await granite.signIn();
    $('#signin-code').textContent = dc.userCode;
    $('#signin-status').textContent = 'Waiting for you to finish signing in…';
    $('#signin-open').onclick = () => granite.openUrl(dc.verificationUri.replace(/^http:/, 'https:'));
    $('#signin-copy').onclick = () => granite.copy(dc.userCode).then(() => toast('Code copied'));
    $('#signin').classList.remove('hidden');
  } catch (e) { showPlayError(e.message); }
}
$('#signin-cancel').onclick = () => { granite.cancelSignIn(); $('#signin').classList.add('hidden'); };
granite.onAuth(async (r) => {
  if (r.ok) { $('#signin').classList.add('hidden'); toast(`Signed in as ${r.account.name}`); await refresh(); return; }
  if (r.code === 'CANCELLED') return;
  $('#signin').classList.add('hidden');
  showPlayError(r.code === 'APP_NOT_APPROVED'
    ? `${r.error}\nApply at aka.ms/mce-reviewappid with your Azure app ID. Approval can take a while.`
    : r.error);
});

// ---------------------------------------------------------------- play
function showPlayError(msg, tail) {
  const n = $('#play-error'); n.textContent = msg; n.classList.remove('hidden');
  if (tail && tail.length) n.append(el('pre', { class: 'mono' }, tail.join('\n')));
}
$('#play-btn').onclick = async () => {
  if (!state.account) return signIn();
  $('#play-error').classList.add('hidden');
  $('#play-btn').disabled = true;
  try { await granite.play(); } catch (e) { showPlayError(e.message); $('#play-btn').disabled = false; $('#progress').classList.add('hidden'); }
};
granite.onProgress((p) => {
  $('#progress').classList.toggle('hidden', p.stage === 'done');
  $('#progress-bar').style.width = `${p.total ? Math.round((100 * p.done) / p.total) : 0}%`;
  $('#progress-text').textContent = p.total > 1 ? `${p.text} · ${p.done} / ${p.total}` : p.text;
});
granite.onGame((g) => {
  state.gameRunning = g.running;
  $('#progress').classList.add('hidden');
  renderWho();
  if (!g.running && g.crashed) showPlayError(`Minecraft closed with an error (code ${g.code}). The last lines of its log:`, g.tail);
});
$('#open-mods').onclick = () => granite.openFolder('mods');
$('#open-game').onclick = () => granite.openFolder('game');

// ---------------------------------------------------------------- servers
function renderServers() {
  const list = $('#server-list'); list.textContent = '';
  for (const s of state.servers) {
    list.append(el('button', { class: `srv${s.name === selected ? ' on' : ''}`, onclick: () => { selected = s.name; renderServers(); } },
      el('div', { class: 'n' }, el('span', { class: `dot ${s.state}` }), s.name),
      el('div', { class: 'm' }, s.state === 'stopped' ? `${s.gamemode} · ${s.difficulty}` : s.state)));
  }
  if (!state.servers.find((s) => s.name === selected)) selected = state.servers[0] ? state.servers[0].name : null;
  renderDetail();
}

function addrRow(label, value, warn) {
  return el('div', { class: 'addr' }, el('b', {}, label), el('span', { class: value ? 'mono' : 'muted' }, value || 'Not available'),
    value ? el('button', { class: 'btn ghost small', onclick: () => granite.copy(value).then(() => toast('Copied')) }, 'Copy') : null);
}

function renderDetail() {
  const d = $('#server-detail'); d.textContent = '';
  const s = state.servers.find((x) => x.name === selected);
  if (!s) { d.append(el('div', { class: 'empty' }, 'Create a server to host a world for your friends.')); return; }
  const running = s.state !== 'stopped';
  d.append(el('div', { class: 'detail-head' },
    el('div', {}, el('h2', {}, s.name), el('div', { class: 'muted' }, s.motd || '')),
    el('div', { class: 'row gap' },
      s.state === 'stopped' ? el('button', { class: 'btn primary', onclick: () => startServer(s) }, 'Start') : null,
      s.state === 'running' ? el('button', { class: 'btn primary', onclick: () => joinServer(s) }, 'Play on it') : null,
      running ? el('button', { class: 'btn', disabled: s.state === 'stopping' ? '' : null, onclick: () => granite.servers.stop(s.name) }, s.state === 'stopping' ? 'Stopping…' : 'Stop') : null)));

  if (s.address) {
    d.append(addrRow('Friends join at', s.address.public), addrRow('Same network', s.address.lan));
    if (s.address.warning) d.append(el('div', { class: 'note warn' }, s.address.warning));
  } else if (s.state === 'starting') {
    d.append(el('div', { class: 'muted mb8' }, 'Starting… the first start downloads Minecraft\'s server and builds the world.'));
  }

  const con = el('div', { class: 'console mono', id: 'console' });
  for (const l of consoles.get(s.name) || []) con.append(lineEl(l));
  d.append(con);
  const input = el('input', { placeholder: running ? 'Type a server command, like "op YourName"' : 'Start the server to use commands', disabled: s.state === 'running' ? null : '' });
  d.append(el('form', { class: 'cmd', onsubmit: (e) => { e.preventDefault(); if (input.value.trim()) { granite.servers.command(s.name, input.value.trim()).catch((err) => toast(err.message)); input.value = ''; } } },
    input, el('button', { class: 'btn', disabled: s.state === 'running' ? null : '' }, 'Send')));
  requestAnimationFrame(() => { con.scrollTop = con.scrollHeight; });

  // settings
  const f = el('form', { onsubmit: async (e) => {
    e.preventDefault();
    const v = Object.fromEntries(new FormData(f));
    v.openPort = f.querySelector('[name=openPort]').checked;
    try { await granite.servers.update(s.name, v); toast('Saved'); await refresh(); } catch (err) { toast(err.message); }
  } },
  el('label', {}, 'Message on the server list', el('input', { name: 'motd', value: s.motd || '', maxlength: 59 })),
  el('div', { class: 'grid2' },
    selectField('Game mode', 'gamemode', ['survival', 'creative', 'adventure'], s.gamemode),
    selectField('Difficulty', 'difficulty', ['peaceful', 'easy', 'normal', 'hard'], s.difficulty),
    el('label', {}, 'Max players', el('input', { name: 'maxPlayers', type: 'number', min: 1, max: 200, value: s.maxPlayers })),
    el('label', {}, 'Port', el('input', { name: 'port', type: 'number', min: 1024, max: 65535, value: s.port }))),
  el('label', {}, `Memory: ${fmtMb(s.memoryMb)}`, el('input', { name: 'memoryMb', type: 'range', min: 1024, max: Math.max(2048, state.totalMb - 2048), step: 512, value: s.memoryMb,
    oninput: (e) => { e.target.parentElement.firstChild.textContent = `Memory: ${fmtMb(Number(e.target.value))}`; } })),
  el('label', { class: 'check' }, el('input', { type: 'checkbox', name: 'openPort', ...(s.openPort ? { checked: '' } : {}) }), 'Open the port on my router automatically (UPnP)'),
  el('div', { class: 'row gap' },
    el('button', { class: 'btn', disabled: running ? '' : null }, running ? 'Stop the server to change settings' : 'Save settings'),
    el('button', { type: 'button', class: 'btn ghost', onclick: () => granite.openFolder('server', s.name) }, 'Open folder'),
    el('button', { type: 'button', class: 'btn ghost danger', disabled: running ? '' : null, onclick: async () => { if (await granite.servers.remove(s.name)) { consoles.delete(s.name); await refresh(); } } }, 'Delete')));
  d.append(el('details', {}, el('summary', {}, 'Server settings'), f));
}

function selectField(label, name, opts, cur) {
  return el('label', {}, label, el('select', { name }, opts.map((o) => el('option', o === cur ? { selected: '' } : {}, o))));
}

function lineEl(l) {
  const cls = l.startsWith('[Granite Launcher]') ? 'gl' : /\/(ERROR|FATAL)\]|Exception/.test(l) ? 'err' : /\/WARN\]/.test(l) ? 'wrn' : null;
  return el('div', cls ? { class: cls } : {}, l);
}

async function startServer(s) {
  if (!s.eulaAccepted) { eulaFor = s.name; $('#eula-check').checked = false; $('#eula-ok').disabled = true; $('#eula').classList.remove('hidden'); return; }
  consoles.set(s.name, []);
  try { await granite.servers.start(s.name); } catch (e) { toast(e.message); }
  await refresh();
}
async function joinServer(s) {
  if (!state.account) return signIn();
  try { await granite.play(`localhost:${s.port}`); } catch (e) { toast(e.message); }
}
$('#eula-check').onchange = (e) => { $('#eula-ok').disabled = !e.target.checked; };
$('#eula-cancel').onclick = () => $('#eula').classList.add('hidden');
$('#eula-ok').onclick = async () => {
  $('#eula').classList.add('hidden');
  await granite.servers.acceptEula(eulaFor);
  await refresh();
  const s = state.servers.find((x) => x.name === eulaFor);
  if (s) startServer(s);
};

granite.onServerLine((n, l) => {
  const arr = consoles.get(n) || []; arr.push(l); if (arr.length > 1500) arr.shift(); consoles.set(n, arr);
  if (n === selected) {
    const c = $('#console');
    if (c) { const stick = c.scrollTop + c.clientHeight >= c.scrollHeight - 30; c.append(lineEl(l)); if (c.childElementCount > 1500) c.firstChild.remove(); if (stick) c.scrollTop = c.scrollHeight; }
  }
});
granite.onServerState(async () => { await refresh(); });
granite.onQuitting(() => toast('Saving your servers before closing…'));

$('#new-server').onclick = () => { $('#newsrv-form').reset(); $('#newsrv-error').textContent = ''; $('#newsrv').classList.remove('hidden'); };
$('#newsrv-cancel').onclick = () => $('#newsrv').classList.add('hidden');
$('#newsrv-form').onsubmit = async (e) => {
  e.preventDefault();
  const v = Object.fromEntries(new FormData(e.target));
  try {
    selected = await granite.servers.create(v.name, v);
    $('#newsrv').classList.add('hidden');
    await refresh();
  } catch (err) { $('#newsrv-error').textContent = err.message; }
};

// ---------------------------------------------------------------- settings
$('#save-client').onclick = async () => {
  state.settings = await granite.saveSettings({ clientId: $('#client-id').value });
  toast('Saved');
};
$('#game-mem').oninput = (e) => { $('#game-mem-v').textContent = fmtMb(Number(e.target.value)); };
$('#game-mem').onchange = async (e) => { state.settings = await granite.saveSettings({ gameMemoryMb: Number(e.target.value) }); };
$('#open-data').onclick = () => granite.openFolder('data');

async function refresh() {
  state = await granite.state();
  $('#mc-version').textContent = `Minecraft ${state.mcVersion} · Fabric · Granite`;
  if (document.activeElement !== $('#client-id')) $('#client-id').value = state.settings.clientId;
  const m = $('#game-mem'); m.max = Math.max(4096, state.totalMb - 2048); m.value = state.settings.gameMemoryMb;
  $('#game-mem-v').textContent = fmtMb(state.settings.gameMemoryMb);
  $('#about').textContent = `Granite Launcher ${state.version}`;
  renderWho();
  renderServers();
}
refresh();
