'use strict';
// Microsoft account sign-in for Minecraft: device code flow -> Xbox Live -> XSTS -> Minecraft services.
// Needs an Azure app registration (public client, personal accounts) that Mojang has approved for the Minecraft API.
const net = require('./net');

// Endpoints can be overridden for tests (GRANITE_AUTH_BASE points every host at one mock server).
function ep() {
  const base = process.env.GRANITE_AUTH_BASE;
  if (base) {
    return {
      ms: `${base}/ms`, xbl: `${base}/xbl/user/authenticate`, xsts: `${base}/xsts/xsts/authorize`,
      mc: `${base}/mc`,
    };
  }
  return {
    ms: 'https://login.microsoftonline.com/consumers/oauth2/v2.0',
    xbl: 'https://user.auth.xboxlive.com/user/authenticate',
    xsts: 'https://xsts.auth.xboxlive.com/xsts/authorize',
    mc: 'https://api.minecraftservices.com',
  };
}

const SCOPE = 'XboxLive.signin offline_access';

class AuthError extends Error {
  constructor(message, code) { super(message); this.code = code; }
}

/** Step 1: ask Microsoft for a device code. Returns { userCode, verificationUri, deviceCode, interval, expiresIn }. */
async function startDeviceCode(clientId) {
  if (!clientId) throw new AuthError('No Azure app ID set. Add it in Settings.', 'NO_CLIENT_ID');
  const r = await net.postForm(`${ep().ms}/devicecode`, { client_id: clientId, scope: SCOPE });
  if (!r.ok) throw new AuthError(describeMsError(r.json) || `Microsoft sign-in failed (HTTP ${r.status})`, 'MS_DEVICECODE');
  return {
    userCode: r.json.user_code,
    verificationUri: r.json.verification_uri,
    deviceCode: r.json.device_code,
    interval: r.json.interval || 5,
    expiresIn: r.json.expires_in || 900,
  };
}

/** Step 2: wait until the user has entered the code. Resolves to Microsoft tokens. */
async function pollDeviceCode(clientId, dc, isCancelled = () => false) {
  let interval = dc.interval;
  const end = Date.now() + dc.expiresIn * 1000;
  while (Date.now() < end) {
    await new Promise((r) => setTimeout(r, interval * 1000));
    if (isCancelled()) throw new AuthError('Sign-in cancelled', 'CANCELLED');
    const r = await net.postForm(`${ep().ms}/token`, {
      grant_type: 'urn:ietf:params:oauth:grant-type:device_code', client_id: clientId, device_code: dc.deviceCode,
    });
    if (r.ok) return r.json;
    const err = r.json && r.json.error;
    if (err === 'authorization_pending') continue;
    if (err === 'slow_down') { interval += 5; continue; }
    if (err === 'authorization_declined') throw new AuthError('Sign-in was declined', 'DECLINED');
    if (err === 'expired_token') break;
    throw new AuthError(describeMsError(r.json) || `Microsoft sign-in failed (HTTP ${r.status})`, 'MS_TOKEN');
  }
  throw new AuthError('The sign-in code expired. Try again.', 'EXPIRED');
}

async function refreshMicrosoft(clientId, refreshToken) {
  const r = await net.postForm(`${ep().ms}/token`, {
    grant_type: 'refresh_token', client_id: clientId, refresh_token: refreshToken, scope: SCOPE,
  });
  if (!r.ok) throw new AuthError('Your sign-in expired. Sign in again.', 'REFRESH_FAILED');
  return r.json;
}

function describeMsError(j) {
  if (!j) return null;
  if (j.error === 'unauthorized_client' || j.error === 'invalid_client') {
    return 'This Azure app ID is not set up for personal Microsoft accounts or public client sign-in.';
  }
  return j.error_description ? j.error_description.split('\r\n')[0] : j.error;
}

const XSTS_ERRORS = {
  2148916227: 'This Xbox account is banned.',
  2148916233: 'This Microsoft account has no Xbox profile. Sign in once at minecraft.net or xbox.com, then try again.',
  2148916235: 'Xbox Live is not available in your country.',
  2148916236: 'This account needs adult verification on xbox.com (South Korea).',
  2148916237: 'This account needs adult verification on xbox.com (South Korea).',
  2148916238: 'This is a child account. An adult must add it to a Microsoft family before it can play.',
};

/** Steps 3-6: Microsoft access token -> Minecraft session { accessToken, uuid, name, xuid, expiresAt }. */
async function minecraftFromMicrosoft(msAccessToken) {
  const e = ep();
  const xbl = await net.postJson(e.xbl, {
    Properties: { AuthMethod: 'RPS', SiteName: 'user.auth.xboxlive.com', RpsTicket: `d=${msAccessToken}` },
    RelyingParty: 'http://auth.xboxlive.com', TokenType: 'JWT',
  }).catch((err) => { throw new AuthError(`Xbox Live sign-in failed (${err.message})`, 'XBL'); });
  const uhs = xbl.DisplayClaims.xui[0].uhs;

  let xsts;
  try {
    xsts = await net.postJson(e.xsts, {
      Properties: { SandboxId: 'RETAIL', UserTokens: [xbl.Token] },
      RelyingParty: 'rp://api.minecraftservices.com/', TokenType: 'JWT',
    });
  } catch (err) {
    let code = null;
    try { code = JSON.parse(err.body).XErr; } catch (x) { /* none */ }
    throw new AuthError(XSTS_ERRORS[code] || `Xbox sign-in failed (${err.message})`, 'XSTS');
  }

  let mc;
  try {
    mc = await net.postJson(`${e.mc}/authentication/login_with_xbox`, { identityToken: `XBL3.0 x=${uhs};${xsts.Token}` });
  } catch (err) {
    if (err.status === 403) {
      throw new AuthError('Mojang has not approved this Azure app ID for Minecraft sign-in yet.', 'APP_NOT_APPROVED');
    }
    throw new AuthError(`Minecraft sign-in failed (${err.message})`, 'MC_LOGIN');
  }
  const auth = { Authorization: `Bearer ${mc.access_token}` };

  let profile;
  try {
    profile = await net.getJson(`${e.mc}/minecraft/profile`, { headers: auth });
  } catch (err) {
    if (err.status === 404) {
      const ent = await net.getJson(`${e.mc}/entitlements/mcstore`, { headers: auth }).catch(() => ({ items: [] }));
      const owns = (ent.items || []).some((i) => /game_minecraft|product_minecraft/.test(i.name));
      throw new AuthError(owns
        ? 'This account owns Minecraft but has no profile yet. Start the official launcher once to pick a name.'
        : 'This Microsoft account does not own Minecraft: Java Edition.', owns ? 'NO_PROFILE' : 'NOT_OWNED');
    }
    throw new AuthError(`Could not read your Minecraft profile (${err.message})`, 'PROFILE');
  }
  return {
    accessToken: mc.access_token,
    expiresAt: Date.now() + (mc.expires_in || 86400) * 1000,
    uuid: profile.id,
    name: profile.name,
    xuid: decodeXuid(xsts) || '0',
  };
}

function decodeXuid(xsts) {
  try { return xsts.DisplayClaims.xui[0].xid || null; } catch (e) { return null; }
}

/** Full refresh used on launch: stored Microsoft refresh token -> fresh Minecraft session. */
async function refreshSession(clientId, stored) {
  if (stored.mc && stored.mc.expiresAt - Date.now() > 10 * 60 * 1000) return stored;
  const ms = await refreshMicrosoft(clientId, stored.refreshToken);
  const mc = await minecraftFromMicrosoft(ms.access_token);
  return { refreshToken: ms.refresh_token || stored.refreshToken, mc };
}

module.exports = { startDeviceCode, pollDeviceCode, minecraftFromMicrosoft, refreshSession, AuthError };
