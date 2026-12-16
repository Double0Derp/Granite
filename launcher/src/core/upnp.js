'use strict';
// Minimal UPnP Internet Gateway Device client: find the router, open/close a TCP port, read the public IP.
const dgram = require('dgram');
const os = require('os');
const net = require('./net');

const SSDP_ADDR = process.env.GRANITE_SSDP_ADDR || '239.255.255.250';
const SSDP_PORT = Number(process.env.GRANITE_SSDP_PORT || 1900);
const SERVICES = [
  'urn:schemas-upnp-org:service:WANIPConnection:2',
  'urn:schemas-upnp-org:service:WANIPConnection:1',
  'urn:schemas-upnp-org:service:WANPPPConnection:1',
];

/** Sends SSDP searches and resolves to the first gateway description URL (or null). */
function discover(timeoutMs = 3000) {
  return new Promise((resolve) => {
    const sock = dgram.createSocket({ type: 'udp4', reuseAddr: true });
    let done = false;
    const finish = (v) => { if (done) return; done = true; clearTimeout(t); try { sock.close(); } catch (e) { /* closed */ } resolve(v); };
    const t = setTimeout(() => finish(null), timeoutMs);
    sock.on('message', (msg, rinfo) => {
      const m = /^location:\s*(.+)$/im.exec(msg.toString());
      if (m) finish({ location: m[1].trim(), from: rinfo.address });
    });
    sock.on('error', () => finish(null));
    sock.bind(0, () => {
      for (const st of ['urn:schemas-upnp-org:device:InternetGatewayDevice:1', 'urn:schemas-upnp-org:device:InternetGatewayDevice:2', ...SERVICES]) {
        const msg = Buffer.from(`M-SEARCH * HTTP/1.1\r\nHOST: ${SSDP_ADDR}:${SSDP_PORT}\r\nMAN: "ssdp:discover"\r\nMX: 2\r\nST: ${st}\r\n\r\n`);
        sock.send(msg, SSDP_PORT, SSDP_ADDR);
      }
    });
  });
}

function tag(xml, name) {
  const m = new RegExp(`<(?:\\w+:)?${name}>([^<]*)</(?:\\w+:)?${name}>`, 'i').exec(xml);
  return m ? m[1].trim() : null;
}

/** Reads the device description and returns { controlUrl, serviceType } of the WAN connection service. */
async function findService(location) {
  const res = await net.request(location);
  const xml = await res.text();
  const base = tag(xml, 'URLBase') || location;
  const blocks = xml.split(/<service>/i).slice(1);
  for (const st of SERVICES) {
    for (const b of blocks) {
      if (tag(b, 'serviceType') === st) {
        return { controlUrl: new URL(tag(b, 'controlURL'), base).toString(), serviceType: st };
      }
    }
  }
  throw new Error('Your router supports UPnP but has no internet connection service');
}

async function soap(svc, action, args) {
  const body = `<?xml version="1.0"?>\r\n<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:${action} xmlns:u="${svc.serviceType}">`
    + Object.entries(args).map(([k, v]) => `<${k}>${v}</${k}>`).join('')
    + `</u:${action}></s:Body></s:Envelope>`;
  const res = await net.request(svc.controlUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'text/xml; charset="utf-8"', SOAPAction: `"${svc.serviceType}#${action}"` },
    body,
  });
  const text = await res.text();
  if (!res.ok) {
    const code = tag(text, 'errorCode');
    const desc = tag(text, 'errorDescription');
    const err = new Error(`Router refused ${action}${code ? ` (UPnP error ${code}${desc ? ': ' + desc : ''})` : ` (HTTP ${res.status})`}`);
    err.upnpCode = code;
    throw err;
  }
  return text;
}

/** The local IPv4 address on the same network as the router. */
function localAddressFor(routerIp) {
  const ifs = os.networkInterfaces();
  let fallback = null;
  for (const list of Object.values(ifs)) {
    for (const a of list || []) {
      if (a.family !== 'IPv4' || a.internal) continue;
      fallback = fallback || a.address;
      if (routerIp && sameSubnet(a.address, routerIp, a.netmask)) return a.address;
    }
  }
  return fallback || '127.0.0.1';
}

function sameSubnet(a, b, mask) {
  const n = (ip) => ip.split('.').reduce((x, o) => (x << 8) + Number(o), 0) >>> 0;
  return (n(a) & n(mask)) === (n(b) & n(mask));
}

function isPrivateOrCgnat(ip) {
  return /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.|127\.|0\.)/.test(ip);
}

/**
 * Opens a TCP port on the router. Returns { externalIp, port, warning } and a close() to remove the mapping.
 * Throws with a plain-language message when it can't.
 */
async function openPort(port, description = 'Granite Minecraft server') {
  const gw = await discover();
  if (!gw) throw new Error('No router answered. UPnP may be switched off in your router settings.');
  const svc = await findService(gw.location);
  const routerIp = new URL(gw.location).hostname;
  const internal = localAddressFor(routerIp);
  const args = (lease) => ({
    NewRemoteHost: '', NewExternalPort: port, NewProtocol: 'TCP', NewInternalPort: port,
    NewInternalClient: internal, NewEnabled: 1, NewPortMappingDescription: description, NewLeaseDuration: lease,
  });
  try {
    await soap(svc, 'AddPortMapping', args(7200));
  } catch (e) {
    if (e.upnpCode === '725') await soap(svc, 'AddPortMapping', args(0)); // router only supports permanent leases
    else if (e.upnpCode === '718') throw new Error(`Port ${port} is already forwarded to another device on your network.`);
    else throw e;
  }
  let externalIp = null;
  try { externalIp = tag(await soap(svc, 'GetExternalIPAddress', {}), 'NewExternalIPAddress'); } catch (e) { /* unknown */ }
  let warning = null;
  if (!externalIp) warning = 'The router did not report your public address.';
  else if (isPrivateOrCgnat(externalIp)) {
    warning = 'Your router is behind another router or your provider uses shared addresses (CGNAT), so friends outside your home probably can\'t connect.';
  }
  // Renew before the 2-hour lease runs out.
  const timer = setInterval(() => soap(svc, 'AddPortMapping', args(7200)).catch(() => {}), 60 * 60 * 1000);
  timer.unref();
  return {
    externalIp, port, internal, warning,
    close: async () => {
      clearInterval(timer);
      try { await soap(svc, 'DeletePortMapping', { NewRemoteHost: '', NewExternalPort: port, NewProtocol: 'TCP' }); } catch (e) { /* lease expires anyway */ }
    },
  };
}

module.exports = { openPort, discover, findService, localAddressFor, isPrivateOrCgnat };
