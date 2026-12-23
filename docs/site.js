'use strict';

// ------------------------------------------------------------ granite slabs
// Draws polished pink granite into each canvas.grain: the same mineral grains as the logo
// (feldspar, quartz, biotite), seeded so the stone looks the same on every visit.
(function slabs() {
  const canvases = document.querySelectorAll('canvas.grain');
  if (!canvases.length) return;
  const GROUND = '#6a453d';
  const GRAINS = [ // colour, share, size
    ['#84544a', 0.30, 1.3], ['#996455', 0.14, 1.1], ['#523530', 0.22, 1.0],
    ['#2c201f', 0.18, 0.75], ['#b9a397', 0.04, 0.65], ['#76696a', 0.05, 0.9],
  ];
  function rng(seed) {
    return () => { seed |= 0; seed = (seed + 0x6d2b79f5) | 0; let t = Math.imul(seed ^ (seed >>> 15), 1 | seed); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
  }
  function draw(c) {
    const box = c.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = Math.max(1, Math.round(box.width)), h = Math.max(1, Math.round(box.height));
    if (c.width === Math.round(w * dpr) && c.height === Math.round(h * dpr)) return;
    c.width = Math.round(w * dpr); c.height = Math.round(h * dpr);
    const ctx = c.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = GROUND; ctx.fillRect(0, 0, w, h);
    const rand = rng(Number(c.dataset.seed) || 1);
    const count = Math.round((w * h) / 26);
    for (let i = 0; i < count; i++) {
      let r = rand(), g = GRAINS[0];
      for (const k of GRAINS) { if ((r -= k[1]) <= 0) { g = k; break; } g = k; }
      const size = g[2] * (0.9 + rand() * 2.6);
      const x = rand() * (w + 8) - 4, y = rand() * (h + 8) - 4;
      const n = 5 + Math.floor(rand() * 3), rot = rand() * Math.PI * 2, stretch = 0.55 + rand() * 0.6;
      ctx.beginPath();
      for (let j = 0; j < n; j++) {
        const a = (j / n) * Math.PI * 2 + (rand() - 0.5) * 0.5;
        const d = size * (0.65 + rand() * 0.35);
        const px = Math.cos(a) * d, py = Math.sin(a) * d * stretch;
        const X = x + px * Math.cos(rot) - py * Math.sin(rot), Y = y + px * Math.sin(rot) + py * Math.cos(rot);
        if (j) ctx.lineTo(X, Y); else ctx.moveTo(X, Y);
      }
      ctx.fillStyle = g[0]; ctx.fill();
    }
    // polish: one broad, soft reflection across the slab
    const sheen = ctx.createLinearGradient(0, 0, w, h);
    sheen.addColorStop(0, 'rgba(255,255,255,0)');
    sheen.addColorStop(0.55, 'rgba(255,255,255,0)');
    sheen.addColorStop(0.7, 'rgba(255,240,232,0.07)');
    sheen.addColorStop(0.85, 'rgba(255,255,255,0)');
    ctx.fillStyle = sheen; ctx.fillRect(0, 0, w, h);
  }
  const redraw = () => canvases.forEach(draw);
  redraw();
  let t = 0;
  if ('ResizeObserver' in window) {
    const ro = new ResizeObserver(() => { clearTimeout(t); t = setTimeout(redraw, 120); });
    canvases.forEach((c) => ro.observe(c));
  }
}());

// ------------------------------------------------------------ chunk race
// Two 32x32 grids fill in at the measured load times, sped up 4x.
(function race() {
  const N = 32, SPEED = 4;
  const runs = [
    { canvas: document.getElementById('c-van'), out: document.getElementById('t-van'), seconds: 23.9 },
    { canvas: document.getElementById('c-gra'), out: document.getElementById('t-gra'), seconds: 12.6 },
  ];
  if (!runs[0].canvas) return;

  // Deterministic terrain seen from above, so both grids show the same world.
  function hash(x, y) { let h = (x * 374761393 + y * 668265263) ^ 0x5bf03635; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) >>> 0) / 4294967295; }
  function noise(x, y) {
    const xi = Math.floor(x), yi = Math.floor(y), xf = x - xi, yf = y - yi;
    const s = (t) => t * t * (3 - 2 * t);
    const a = hash(xi, yi), b = hash(xi + 1, yi), c = hash(xi, yi + 1), d = hash(xi + 1, yi + 1);
    return a + (b - a) * s(xf) + (c - a) * s(yf) + (a - b - c + d) * s(xf) * s(yf);
  }
  const tiles = [];
  for (let y = 0; y < N; y++) {
    for (let x = 0; x < N; x++) {
      const h = noise(x / 7, y / 7) * 0.7 + noise(x / 3, y / 3) * 0.3;
      const color = h < 0.32 ? '#3f6f9e' : h < 0.37 ? '#c9b98a' : h > 0.74 ? '#7d7a76' : (hash(x, y) > 0.5 ? '#5f8a36' : '#557f30');
      const dist = Math.hypot(x - N / 2 + 0.5, y - N / 2 + 0.5) / (N * 0.71);
      tiles.push({ x, y, color, order: dist * 0.75 + hash(y, x) * 0.25 });
    }
  }
  const sorted = tiles.slice().sort((a, b) => a.order - b.order);
  sorted.forEach((t, i) => { const p = (i + 1) / sorted.length; t.at = p; });

  function draw(run, fraction) {
    const ctx = run.canvas.getContext('2d');
    const cell = run.canvas.width / N;
    ctx.fillStyle = '#c9c5c1';
    ctx.fillRect(0, 0, run.canvas.width, run.canvas.height);
    for (const t of tiles) {
      ctx.fillStyle = t.at <= fraction ? t.color : '#b7b2ad';
      ctx.fillRect(t.x * cell + 0.5, t.y * cell + 0.5, cell - 1, cell - 1);
    }
  }
  // Loading is slow at first, fastest in the middle, slow for the last few chunks.
  const ease = (p) => (p < 0.5 ? 2 * p * p : 1 - Math.pow(-2 * p + 2, 2) / 2);

  const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  let raf = 0;
  function finish() { runs.forEach((r) => { draw(r, 1); r.out.textContent = `${r.seconds.toFixed(1)} s`; }); }
  function play() {
    cancelAnimationFrame(raf);
    if (reduce) { finish(); return; }
    const start = performance.now();
    const step = (now) => {
      const real = ((now - start) / 1000) * SPEED;
      let running = false;
      for (const r of runs) {
        const p = Math.min(1, real / r.seconds);
        draw(r, ease(p));
        r.out.textContent = `${Math.min(real, r.seconds).toFixed(1)} s`;
        if (p < 1) running = true;
      }
      if (running) raf = requestAnimationFrame(step);
    };
    raf = requestAnimationFrame(step);
  }

  runs.forEach((r) => draw(r, 0));
  document.getElementById('replay').addEventListener('click', play);
  if ('IntersectionObserver' in window) {
    const io = new IntersectionObserver((es) => { if (es.some((e) => e.isIntersecting)) { io.disconnect(); play(); } }, { threshold: 0.4 });
    io.observe(runs[0].canvas);
  } else { play(); }
}());

// ------------------------------------------------------------ downloads
// Links point at the newest release on GitHub. Without JavaScript, or if GitHub can't be reached,
// every file link goes to the releases page instead.
(function downloads() {
  if (!document.querySelector('a[data-asset]')) return; // the jars are plain links; this is for release files
  const repo = document.querySelector('meta[name=granite-repo]').content.trim();
  const releases = `https://github.com/${repo}/releases`;
  const $ = (s) => document.querySelector(s);
  const $$ = (s) => document.querySelectorAll(s);
  $$('a[data-asset]').forEach((a) => { a.href = releases; });

  const patterns = {
    win: /^Granite-Launcher-Setup-.+\.exe$/,
    winzip: /^Granite-Launcher-.+-win-x64\.zip$/,
    macarm: /^Granite-Launcher-.+-mac-arm64\.zip$/,
    macx64: /^Granite-Launcher-.+-mac-x64\.zip$/,
    appimage: /^Granite-Launcher-.+-linux-.+\.AppImage$/,
    targz: /^Granite-Launcher-.+-linux-x64\.tar\.gz$/,
    server: /^granite-\d[\w.+-]*\.jar$/,
    server264: /^granite-26\.4-[\w.+-]*\.jar$/,
    server12111: /^granite-1\.21\.11-[\w.+-]*\.jar$/,
    core: /^granite-core-.+\.jar$/,
    core264: /^granite-core-(?:mc26\.4-)?\d.*\.jar$/,
    core12111: /^granite-core-mc1\.21\.11-.+\.jar$/,
    sums: /^SHA256SUMS\.txt$/,
  };

  function size(bytes) {
    const mb = bytes / 1048576;
    return mb < 10 ? `${mb.toFixed(1)} MB` : `${Math.round(mb)} MB`;
  }

  async function detect() {
    const ua = navigator.userAgent;
    const hints = navigator.userAgentData;
    if ((hints && hints.mobile) || /Android|iPhone|iPad|iPod|CrOS/.test(ua)) return null;
    if (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1) return null; // iPad asking for the desktop site
    if (/Windows/.test(ua)) return { os: 'win' };
    if (/Macintosh|Mac OS X/.test(ua)) {
      let arch = null;
      if (hints && hints.getHighEntropyValues) {
        try { arch = (await hints.getHighEntropyValues(['architecture'])).architecture; } catch (e) { /* unknown */ }
      }
      return { os: 'mac', arch };
    }
    if (/Linux/.test(ua)) return { os: 'linux' };
    return null;
  }

  // The button and line of text for this computer.
  function choose(sys, find, version) {
    const pick = pickFor(sys, find);
    return pick && Object.assign(pick, { version });
  }
  function pickFor(sys, find) {
    if (!sys) return null;
    if (sys.os === 'win') {
      return { asset: find('win'), text: `Download for Windows`, desc: 'Installer for Windows 10 and 11', extra: 'A portable zip is in the table below.', key: 'win' };
    }
    if (sys.os === 'mac') {
      if (sys.arch === 'x86') return { asset: find('macx64'), text: 'Download for Mac with Intel', desc: 'For Macs with an Intel processor', extra: '', key: 'macx64' };
      const known = sys.arch === 'arm';
      return {
        asset: find('macarm'), text: 'Download for Mac',
        desc: known ? 'For Macs with Apple silicon' : 'For Macs with Apple silicon (M1 or later)', extra: known ? '' : 'Macs with an Intel processor need the Intel download in the table below.',
        key: 'macarm',
      };
    }
    return { asset: find('appimage'), text: 'Download for Linux', desc: 'AppImage for x86-64 Linux', extra: 'A tar.gz is in the table below.', key: 'appimage' };
  }

  function fillServerCommand(find) {
    [['server264', '#server-cmd'], ['server12111', '#server-cmd-11']].forEach(([key, sel]) => {
      const jar = find(key);
      if (jar && $(sel)) $(sel).textContent = `java -Xms4G -Xmx4G -jar ${jar.name} nogui`;
    });
  }

  const line = $('#release-line') || document.createElement('p');
  const ready = detect();
  fetch(`https://api.github.com/repos/${repo}/releases?per_page=10`, { headers: { Accept: 'application/vnd.github+json' } })
    .then((r) => (r.ok ? r.json() : Promise.reject(new Error(`GitHub answered ${r.status}`))))
    .then(async (list) => {
      const rel = list.find((r) => !r.draft && r.assets.some((a) => patterns.win.test(a.name) || patterns.server.test(a.name)));
      if (!rel) {
        line.textContent = 'The first release is being built. ';
        line.append(Object.assign(document.createElement('a'), { href: releases, textContent: 'Check the releases page' }), ' for its progress.');
        return;
      }
      const find = (key) => rel.assets.find((a) => patterns[key].test(a.name));
      const version = (rel.tag_name || '').replace(/^v/, '');
      const date = new Date(rel.published_at).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' });
      line.textContent = `${rel.name || rel.tag_name}, released ${date}${rel.prerelease ? ' as a beta' : ''}.`;

      $$('a[data-asset]').forEach((a) => {
        const asset = find(a.dataset.asset);
        a.href = asset ? asset.browser_download_url : rel.html_url;
      });
      $$('[data-size]').forEach((s) => {
        const asset = find(s.dataset.size);
        s.textContent = asset ? size(asset.size) : '';
      });
      fillServerCommand(find);

      const launcherVersion = ((find('win') || find('appimage') || find('macarm') || {}).name || '').match(/(\d+\.\d+\.\d+[\w.-]*?)(?=-(?:win|mac|linux)|\.exe)/);
      const pick = choose(await ready, find, launcherVersion ? launcherVersion[1] : version);
      if (pick && pick.asset && $('#pick')) {
        const main = $('#pick-main');
        main.href = pick.asset.browser_download_url;
        main.textContent = pick.text;
        $('#pick-fine').textContent = `${pick.desc}, version ${pick.version}, ${size(pick.asset.size)}. ${pick.extra}`.trim();
        $('#pick').hidden = false;
        const hero = $('#hero-dl') || document.createElement('a');
        hero.href = pick.asset.browser_download_url;
        hero.textContent = pick.text;
        const row = document.querySelector(`tr[data-os="${pick.key.startsWith('mac') ? 'mac' : pick.key === 'appimage' ? 'linux' : 'win'}"]`);
        if (row) row.classList.add('here');
      }
    })
    .catch(() => {
      line.textContent = 'Couldn\'t reach GitHub to list the files. ';
      line.append(Object.assign(document.createElement('a'), { href: releases, textContent: 'Open the releases page' }), ' instead.');
    });
}());
