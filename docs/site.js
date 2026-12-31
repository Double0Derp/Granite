'use strict';
document.documentElement.classList.add('has-js');
const $ = (s) => document.querySelector(s);

// ---- version picker, start command
(function picker() {
  const mc = $('#mc'), mem = $('#mem'), dl = $('#dl'), info = $('#dl-info'), cmd = $('#cmd'), copy = $('#copy');
  if (!mc) return;
  const base = document.querySelector('meta[name="granite-release"]').content;
  const wanted = new URLSearchParams(location.search).get('v');
  if (wanted && [...mc.options].some((o) => o.value === wanted)) mc.value = wanted;
  function update() {
    const o = mc.selectedOptions[0];
    dl.href = `${base}/${o.dataset.jar}`;
    dl.textContent = `Download Granite ${o.textContent}`;
    info.textContent = `${o.dataset.size}. Needs ${o.dataset.java}${'own' in o.dataset ? " and your own copy of the original server.jar, because Mojang doesn't offer it any more" : ''}.`;
    cmd.textContent = `java -Xms${mem.value}G -Xmx${mem.value}G -jar ${o.dataset.jar} nogui`;
  }
  mc.addEventListener('change', () => { update(); history.replaceState(null, '', `?v=${mc.value}${location.hash}`); });
  mem.addEventListener('change', update);
  copy.addEventListener('click', async () => {
    let ok = true;
    try { await navigator.clipboard.writeText(cmd.textContent); } catch (e) {
      const r = document.createRange(); r.selectNodeContents(cmd);
      const s = getSelection(); s.removeAllRanges(); s.addRange(r); ok = document.execCommand('copy');
    }
    copy.textContent = ok ? 'Copied' : 'Selected'; setTimeout(() => { copy.textContent = 'Copy'; }, 1600);
  });
  update();
}());

// ---- the race: two 32x32 grids fill in at the measured load times, four times as fast
(function race() {
  const panels = [...document.querySelectorAll('.panel')];
  if (!panels.length) return;
  const N = 32, SPEED = 4;
  const lanes = ['fabric', 'granite'].map((k) => ({ key: k, canvas: $(`#c-${k}`), out: $(`#t-${k}`), seconds: 0 }));
  const hash = (x, y) => { let h = (x * 374761393 + y * 668265263) ^ 0x5bf03635; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) >>> 0) / 4294967295; };
  const noise = (x, y) => {
    const xi = Math.floor(x), yi = Math.floor(y), s = (t) => t * t * (3 - 2 * t), u = s(x - xi), v = s(y - yi);
    const a = hash(xi, yi), b = hash(xi + 1, yi), c = hash(xi, yi + 1), d = hash(xi + 1, yi + 1);
    return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
  };
  const tiles = [];
  for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
    const h = noise(x / 7, y / 7) * 0.7 + noise(x / 3, y / 3) * 0.3;
    const color = h < 0.32 ? '#3f6f9e' : h < 0.37 ? '#c9b98a' : h > 0.74 ? '#7d7a76' : hash(x, y) > 0.5 ? '#5f8a36' : '#557f30';
    tiles.push({ x, y, color, order: Math.hypot(x - 15.5, y - 15.5) / 30 + hash(y, x) * 0.25 });
  }
  tiles.sort((a, b) => a.order - b.order);
  function draw(lane, p) {
    const ctx = lane.canvas.getContext('2d'), c = lane.canvas.width / N, shown = Math.round(p * tiles.length);
    ctx.clearRect(0, 0, lane.canvas.width, lane.canvas.height);
    tiles.forEach((t, i) => { ctx.fillStyle = i < shown ? t.color : '#332c2f'; ctx.fillRect(t.x * c + 0.5, t.y * c + 0.5, c - 1, c - 1); });
  }
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  let raf = 0;
  function play() {
    cancelAnimationFrame(raf);
    const t0 = performance.now();
    (function step(now) {
      const at = still ? Infinity : Math.max(0, now - t0) / 1000 * SPEED;
      for (const l of lanes) { draw(l, Math.min(1, at / l.seconds)); l.out.textContent = `${Math.min(at, l.seconds).toFixed(1)} s`; }
      if (lanes.some((l) => at < l.seconds)) raf = requestAnimationFrame(step);
      times(at);
    }(t0));
  }
  // how many times as fast: counts up while plain Fabric is still loading, and ends on the measured figure
  function times(at) {
    const [f, g] = lanes.map((l) => l.seconds);
    $('#times').textContent = `${(Math.max(g, Math.min(at, f)) / g).toFixed(1)}×`;
  }
  function show(p, run) {
    panels.forEach((q) => { q.hidden = q !== p; });
    [...$('#tabs').children].forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.v === p.dataset.v)));
    lanes.forEach((l) => { l.seconds = Number(p.dataset[l.key]); draw(l, 0); l.out.textContent = `${l.seconds.toFixed(1)} s`; });
    times(Infinity); $('#times-v').textContent = p.dataset.v;
    if (run) play();
  }
  panels.forEach((p) => {
    const b = document.createElement('button');
    b.type = 'button'; b.textContent = p.dataset.v; b.dataset.v = p.dataset.v;
    b.addEventListener('click', () => show(p, true));
    $('#tabs').append(b);
  });
  show(panels[0], false);
  $('#replay').addEventListener('click', play);
  const io = new IntersectionObserver((es) => { if (es.some((e) => e.isIntersecting)) { io.disconnect(); play(); } }, { threshold: 0.3 });
  io.observe(lanes[0].canvas);
}());
