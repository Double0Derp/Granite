'use strict';
// Networking helpers: proxy-aware fetch, JSON, verified downloads with retries and a concurrency pool.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { Readable } = require('stream');
const { pipeline } = require('stream/promises');

let dispatcherSet = false;
function setupProxy() {
  if (dispatcherSet) return;
  dispatcherSet = true;
  const env = process.env;
  if (env.HTTPS_PROXY || env.https_proxy || env.HTTP_PROXY || env.http_proxy) {
    try {
      const { EnvHttpProxyAgent, setGlobalDispatcher } = require('undici');
      setGlobalDispatcher(new EnvHttpProxyAgent());
    } catch (e) { /* plain fetch */ }
  }
}

const UA = 'GraniteLauncher/0.1.0';

async function request(url, opts = {}) {
  setupProxy();
  const headers = Object.assign({ 'User-Agent': UA }, opts.headers || {});
  const res = await fetch(url, Object.assign({}, opts, { headers }));
  return res;
}

async function getJson(url, opts = {}) {
  const res = await request(url, opts);
  const text = await res.text();
  if (!res.ok) {
    const err = new Error(`HTTP ${res.status} from ${new URL(url).host}`);
    err.status = res.status; err.body = text;
    throw err;
  }
  return text ? JSON.parse(text) : null;
}

async function postJson(url, body, headers = {}) {
  return getJson(url, {
    method: 'POST',
    headers: Object.assign({ 'Content-Type': 'application/json', Accept: 'application/json' }, headers),
    body: JSON.stringify(body),
  });
}

async function postForm(url, form) {
  const res = await request(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams(form).toString(),
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch (e) { /* not json */ }
  return { status: res.status, ok: res.ok, json, text };
}

function hashFile(file, algo) {
  return new Promise((resolve, reject) => {
    const h = crypto.createHash(algo);
    fs.createReadStream(file).on('error', reject).on('data', (d) => h.update(d)).on('end', () => resolve(h.digest('hex')));
  });
}

/** True if file exists with the expected size/hash (sha1 or sha512, whichever is given). */
async function isValid(file, { sha1, sha512, size } = {}) {
  let st;
  try { st = await fs.promises.stat(file); } catch (e) { return false; }
  if (size != null && st.size !== size) return false;
  if (sha1) return (await hashFile(file, 'sha1')) === sha1.toLowerCase();
  if (sha512) return (await hashFile(file, 'sha512')) === sha512.toLowerCase();
  return st.size > 0;
}

/** Download url to file, verifying hash; skips if already valid. Returns bytes written (0 if skipped). */
async function download(url, file, expect = {}, attempts = 3) {
  if (await isValid(file, expect)) return 0;
  await fs.promises.mkdir(path.dirname(file), { recursive: true });
  const tmp = file + '.part';
  let last;
  for (let i = 0; i < attempts; i++) {
    try {
      const res = await request(url);
      if (!res.ok) throw new Error(`HTTP ${res.status} for ${url}`);
      await pipeline(Readable.fromWeb(res.body), fs.createWriteStream(tmp));
      if (!(await isValid(tmp, expect))) throw new Error(`Checksum mismatch for ${path.basename(file)}`);
      await fs.promises.rename(tmp, file);
      return (await fs.promises.stat(file)).size;
    } catch (e) {
      last = e;
      await new Promise((r) => setTimeout(r, 500 * (i + 1)));
    }
  }
  try { await fs.promises.unlink(tmp); } catch (e) { /* none */ }
  throw last;
}

/** Run tasks with limited concurrency; onDone(i) after each. */
async function pool(items, limit, fn, onDone) {
  let next = 0, done = 0;
  const errors = [];
  async function worker() {
    while (next < items.length) {
      const i = next++;
      try { await fn(items[i], i); } catch (e) { errors.push(e); }
      done++;
      if (onDone) onDone(done, items.length);
    }
  }
  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, worker));
  if (errors.length) {
    const e = new Error(`${errors.length} download(s) failed: ${errors[0].message}`);
    e.errors = errors;
    throw e;
  }
}

module.exports = { request, getJson, postJson, postForm, download, isValid, hashFile, pool };
