'use strict';
// Offline tests: mock Microsoft/Xbox/Mojang sign-in, fake UPnP router, and hosting a real Granite server.
const http = require('http');
const dgram = require('dgram');
const assert = require('assert');
const path = require('path');
const fs = require('fs');
const os = require('os');

let passed = 0, failed = 0;
async function test(name, fn) {
  try { await fn(); passed++; console.log(`  ok   ${name}`); } catch (e) { failed++; console.log(`  FAIL ${name}\n       ${e.stack.split('\n').slice(0, 3).join('\n       ')}`); }
}

function listen(handler) {
  return new Promise((r) => { const s = http.createServer(handler); s.listen(0, '127.0.0.1', () => r(s)); });
}
function body(req) { return new Promise((r) => { let b = ''; req.on('data', (d) => (b += d)); req.on('end', () => r(b)); }); }

// ---------------------------------------------------------------- mock sign-in services
function mockAuth(mode) {
  let polls = 0;
  return listen(async (req, res) => {
    const b = await body(req);
    const send = (code, obj) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(obj)); };
    const u = req.url;
    if (u === '/ms/devicecode') {
      const p = new URLSearchParams(b);
      if (p.get('client_id') === 'bad') return send(400, { error: 'unauthorized_client' });
      assert.strictEqual(p.get('scope'), 'XboxLive.signin offline_access');
      return send(200, { user_code: 'ABCD-1234', verification_uri: 'https://microsoft.com/link', device_code: 'dev123', interval: 0.01, expires_in: 5 });
    }
    if (u === '/ms/token') {
      const p = new URLSearchParams(b);
      if (p.get('grant_type') === 'refresh_token') return send(200, { access_token: 'ms-access-2', refresh_token: 'ms-refresh-2' });
      if (mode === 'declined') return send(400, { error: 'authorization_declined' });
      if (polls++ < 2) return send(400, { error: 'authorization_pending' });
      return send(200, { access_token: 'ms-access', refresh_token: 'ms-refresh' });
    }
    if (u === '/xbl/user/authenticate') {
      const j = JSON.parse(b);
      assert.ok(j.Properties.RpsTicket.startsWith('d=ms-access'));
      return send(200, { Token: 'xbl-token', DisplayClaims: { xui: [{ uhs: 'uhs123' }] } });
    }
    if (u === '/xsts/xsts/authorize') {
      if (mode === 'noxbox') return send(401, { XErr: 2148916233 });
      if (mode === 'child') return send(401, { XErr: 2148916238 });
      return send(200, { Token: 'xsts-token', DisplayClaims: { xui: [{ uhs: 'uhs123', xid: '2535400000000001' }] } });
    }
    if (u === '/mc/authentication/login_with_xbox') {
      if (mode === 'notapproved') return send(403, { error: 'Forbidden' });
      assert.strictEqual(JSON.parse(b).identityToken, 'XBL3.0 x=uhs123;xsts-token');
      return send(200, { access_token: 'mc-token', expires_in: 86400 });
    }
    if (u === '/mc/minecraft/profile') {
      assert.strictEqual(req.headers.authorization, 'Bearer mc-token');
      if (mode === 'notowned' || mode === 'noprofile') return send(404, { error: 'NOT_FOUND' });
      return send(200, { id: '069a79f444e94726a5befca90e38aaf5', name: 'Notch' });
    }
    if (u === '/mc/entitlements/mcstore') {
      return send(200, { items: mode === 'noprofile' ? [{ name: 'game_minecraft' }] : [] });
    }
    send(404, {});
  });
}

async function signIn(mode, clientId = 'client-1') {
  const s = await mockAuth(mode);
  process.env.GRANITE_AUTH_BASE = `http://127.0.0.1:${s.address().port}`;
  delete require.cache[require.resolve('../src/core/auth')];
  const auth = require('../src/core/auth');
  try {
    const dc = await auth.startDeviceCode(clientId);
    const ms = await auth.pollDeviceCode(clientId, dc);
    const mc = await auth.minecraftFromMicrosoft(ms.access_token);
    return { dc, ms, mc, auth };
  } finally { s.close(); }
}

// ---------------------------------------------------------------- fake UPnP router
async function fakeRouter(opts = {}) {
  const state = { mappings: new Map(), calls: [] };
  const httpSrv = await listen(async (req, res) => {
    if (req.url === '/desc.xml') {
      res.writeHead(200, { 'Content-Type': 'text/xml' });
      return res.end(`<?xml version="1.0"?><root><device><deviceType>urn:schemas-upnp-org:device:InternetGatewayDevice:1</deviceType><deviceList><device><deviceList><device><serviceList><service><serviceType>urn:schemas-upnp-org:service:WANIPConnection:1</serviceType><controlURL>/ctl/IPConn</controlURL></service></serviceList></device></deviceList></device></deviceList></device></root>`);
    }
    const b = await body(req);
    const action = /#(\w+)"/.exec(req.headers.soapaction)[1];
    state.calls.push(action);
    const val = (n) => (new RegExp(`<${n}>([^<]*)</${n}>`).exec(b) || [])[1];
    const fault = (code) => { res.writeHead(500); res.end(`<s:Envelope><s:Body><s:Fault><detail><UPnPError><errorCode>${code}</errorCode><errorDescription>x</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>`); };
    if (action === 'AddPortMapping') {
      if (opts.onlyPermanent && val('NewLeaseDuration') !== '0') return fault(725);
      if (opts.conflict) return fault(718);
      state.mappings.set(val('NewExternalPort'), { client: val('NewInternalClient'), lease: val('NewLeaseDuration') });
    } else if (action === 'DeletePortMapping') {
      state.mappings.delete(val('NewExternalPort'));
    } else if (action === 'GetExternalIPAddress') {
      res.writeHead(200); return res.end(`<s:Envelope><s:Body><u:GetExternalIPAddressResponse><NewExternalIPAddress>${opts.externalIp || '203.0.113.7'}</NewExternalIPAddress></u:GetExternalIPAddressResponse></s:Body></s:Envelope>`);
    }
    res.writeHead(200); res.end('<s:Envelope><s:Body/></s:Envelope>');
  });
  const ssdp = dgram.createSocket('udp4');
  await new Promise((r) => ssdp.bind(0, '127.0.0.1', r));
  ssdp.on('message', (msg, rinfo) => {
    if (!/M-SEARCH/.test(msg.toString())) return;
    ssdp.send(Buffer.from(`HTTP/1.1 200 OK\r\nST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\nLOCATION: http://127.0.0.1:${httpSrv.address().port}/desc.xml\r\n\r\n`), rinfo.port, rinfo.address);
  });
  process.env.GRANITE_SSDP_ADDR = '127.0.0.1';
  process.env.GRANITE_SSDP_PORT = String(ssdp.address().port);
  delete require.cache[require.resolve('../src/core/upnp')];
  return { state, close: () => { httpSrv.close(); ssdp.close(); } };
}

(async () => {
  console.log('Sign-in');
  await test('full sign-in returns a Minecraft session', async () => {
    const { dc, mc } = await signIn('ok');
    assert.strictEqual(dc.userCode, 'ABCD-1234');
    assert.strictEqual(mc.name, 'Notch');
    assert.strictEqual(mc.accessToken, 'mc-token');
    assert.strictEqual(mc.xuid, '2535400000000001');
  });
  const expectFail = async (mode, code, re) => {
    try { await signIn(mode); assert.fail('should have failed'); } catch (e) { assert.strictEqual(e.code, code, e.message); assert.match(e.message, re); }
  };
  await test('app not approved by Mojang is explained', () => expectFail('notapproved', 'APP_NOT_APPROVED', /not approved/));
  await test('account without Xbox profile is explained', () => expectFail('noxbox', 'XSTS', /no Xbox profile/));
  await test('child account is explained', () => expectFail('child', 'XSTS', /child account/));
  await test('account without Minecraft is explained', () => expectFail('notowned', 'NOT_OWNED', /does not own/));
  await test('owned but no profile name is explained', () => expectFail('noprofile', 'NO_PROFILE', /pick a name/));
  await test('declined sign-in is explained', () => expectFail('declined', 'DECLINED', /declined/));
  await test('missing app ID is explained', async () => {
    const auth = require('../src/core/auth');
    await assert.rejects(auth.startDeviceCode(''), /Azure app ID/);
  });
  await test('refresh gives a new session', async () => {
    const s = await mockAuth('ok');
    process.env.GRANITE_AUTH_BASE = `http://127.0.0.1:${s.address().port}`;
    delete require.cache[require.resolve('../src/core/auth')];
    const auth = require('../src/core/auth');
    const r = await auth.refreshSession('client-1', { refreshToken: 'old', mc: { expiresAt: 0 } });
    s.close();
    assert.strictEqual(r.refreshToken, 'ms-refresh-2');
    assert.strictEqual(r.mc.name, 'Notch');
  });

  console.log('Port opening (UPnP)');
  await test('opens and closes a port', async () => {
    const r = await fakeRouter();
    const upnp = require('../src/core/upnp');
    const m = await upnp.openPort(25565);
    assert.strictEqual(m.externalIp, '203.0.113.7');
    assert.strictEqual(m.warning, null);
    assert.ok(r.state.mappings.has('25565'));
    await m.close();
    assert.ok(!r.state.mappings.has('25565'));
    r.close();
  });
  await test('falls back to a permanent mapping when leases are unsupported', async () => {
    const r = await fakeRouter({ onlyPermanent: true });
    const m = await require('../src/core/upnp').openPort(25566);
    assert.strictEqual(r.state.mappings.get('25566').lease, '0');
    await m.close(); r.close();
  });
  await test('warns about CGNAT addresses', async () => {
    const r = await fakeRouter({ externalIp: '100.72.1.9' });
    const m = await require('../src/core/upnp').openPort(25567);
    assert.match(m.warning, /CGNAT/);
    await m.close(); r.close();
  });
  await test('explains a port already used by another device', async () => {
    const r = await fakeRouter({ conflict: true });
    await assert.rejects(require('../src/core/upnp').openPort(25568), /already forwarded/);
    r.close();
  });
  await test('no router is explained', async () => {
    process.env.GRANITE_SSDP_ADDR = '127.0.0.1'; process.env.GRANITE_SSDP_PORT = '9';
    delete require.cache[require.resolve('../src/core/upnp')];
    await assert.rejects(require('../src/core/upnp').openPort(25569), /No router answered/);
  });

  console.log('Hosting a Granite server');
  const java = process.env.GRANITE_TEST_JAVA;
  if (!java) { console.log('  skip (set GRANITE_TEST_JAVA)'); }
  else {
    await test('create, start, open port, run a command, stop', async () => {
      const r = await fakeRouter();
      const { ServerHost } = require('../src/core/server');
      const root = fs.mkdtempSync(path.join(os.tmpdir(), 'granite-host-'));
      const host = new ServerHost(root, path.join(__dirname, '..', 'resources', 'server', 'granite-server.jar'));
      const name = host.create('Test SMP', { motd: 'hello', port: 25599, memoryMb: 1536, seed: '12345' });
      await assert.rejects(host.start(name, java), /EULA/);
      host.acceptEula(name);
      const lines = [];
      host.on('line', (n, l) => lines.push(l));
      const ready = new Promise((res, rej) => {
        const t = setTimeout(() => rej(new Error('server did not report a public address in 240s')), 240000);
        host.on('state', (n, st, info) => { if (st === 'running' && info.address && info.address.public) { clearTimeout(t); res(info.address); } });
      });
      await host.start(name, java);
      const addr = await ready;
      assert.strictEqual(addr.public, '203.0.113.7:25599');
      assert.ok(r.state.mappings.has('25599'));
      host.command(name, 'say granite-test');
      await new Promise((res) => setTimeout(res, 1500));
      assert.ok(lines.some((l) => l.includes('granite-test')), 'command output missing');
      assert.strictEqual(host.list()[0].state, 'running');
      await host.stop(name);
      await new Promise((res) => setTimeout(res, 300));
      assert.ok(!r.state.mappings.has('25599'), 'port still open after stop');
      assert.ok(lines.some((l) => /Saving chunks|All dimensions are saved/.test(l)), 'world not saved');
      assert.ok(fs.existsSync(path.join(root, 'servers', 'Test SMP', 'world', 'level.dat')));
      assert.strictEqual(host.list()[0].state, 'stopped');
      r.close();
    });
  }

  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
})();
