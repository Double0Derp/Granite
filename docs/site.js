'use strict';

// ------------------------------------------------------------ chunk race
// Two 32x32 grids fill in at the measured load times, sped up 4x.
(function race() {
  const N = 32, SPEED = 4;
  const runs = [
    { canvas: document.getElementById('c-van'), out: document.getElementById('t-van'), seconds: 16.7 },
    { canvas: document.getElementById('c-gra'), out: document.getElementById('t-gra'), seconds: 10.6 },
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

// ------------------------------------------------------------ download links
// The repository is read from <meta name="granite-repo">, or from the GitHub Pages address <owner>.github.io/<repo>/.
(function downloads() {
  let repo = document.querySelector('meta[name=granite-repo]').content.trim();
  const host = location.hostname;
  if (!repo && host.endsWith('.github.io')) {
    const owner = host.split('.')[0];
    const first = location.pathname.split('/').filter(Boolean)[0];
    repo = `${owner}/${first || host}`;
  }
  const line = document.getElementById('release-line');
  if (!repo) { line.textContent = 'Download links appear here once the site is published on GitHub Pages.'; return; }

  const releases = `https://github.com/${repo}/releases`;
  document.querySelectorAll('[data-repo-link]').forEach((a) => { a.href = `https://github.com/${repo}`; });
  document.querySelectorAll('a[data-asset]').forEach((a) => { if (a.getAttribute('href') === '#') a.href = releases; });

  const patterns = {
    server: /^granite-[\d.]+-.*\.jar$/,
    core: /^granite-core-.*\.jar$/,
    win: /Setup.*\.exe$/,
    winzip: /-win\.zip$/,
    macarm: /arm64-mac\.zip$/,
    macx64: /\d-mac\.zip$|beta-mac\.zip$/,
    appimage: /\.AppImage$/,
    targz: /\.tar\.gz$/,
  };
  fetch(`https://api.github.com/repos/${repo}/releases?per_page=1`, { headers: { Accept: 'application/vnd.github+json' } })
    .then((r) => (r.ok ? r.json() : Promise.reject(new Error(r.status))))
    .then((list) => {
      const rel = list[0];
      if (!rel) { line.innerHTML = ''; line.append('No release yet. Watch the ', Object.assign(document.createElement('a'), { href: releases, textContent: 'releases page' }), '.'); return; }
      line.textContent = `Files from ${rel.name || rel.tag_name}, released ${new Date(rel.published_at).toLocaleDateString()}.`;
      const find = (key) => rel.assets.find((a) => patterns[key].test(a.name));
      document.querySelectorAll('a[data-asset]').forEach((a) => {
        let key = a.dataset.asset;
        if (key === 'launcher') key = detectLauncher();
        const asset = key && find(key);
        if (asset) a.href = asset.browser_download_url;
        else if (a.dataset.asset !== 'launcher') a.href = rel.html_url;
      });
    })
    .catch(() => { /* links stay on the releases page */ });

  function detectLauncher() {
    const ua = navigator.userAgent;
    if (/Windows/.test(ua)) return 'win';
    if (/Mac OS X/.test(ua)) return null; // Apple silicon vs Intel can't be told apart reliably; use the table.
    if (/Linux/.test(ua) && !/Android/.test(ua)) return 'appimage';
    return null;
  }
}());
