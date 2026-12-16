'use strict';
// Builds the Java command line for Minecraft + Fabric and starts the game.
const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');
const { rulesAllow } = require('./install');

function substitute(arg, vars) {
  return arg.replace(/\$\{([a-zA-Z_]+)\}/g, (m, k) => (k in vars ? vars[k] : m));
}

function collect(args, features) {
  const out = [];
  for (const a of args || []) {
    if (typeof a === 'string') { out.push(a); continue; }
    if (!rulesAllow(a.rules, features)) continue;
    if (Array.isArray(a.value)) out.push(...a.value); else out.push(a.value);
  }
  return out;
}

/**
 * install: result of Installer.installAll. session: { name, uuid, accessToken, xuid }.
 * opts: { gameDir, root, memoryMb, joinServer, width, height, launcherVersion }
 */
function buildCommand(install, session, opts) {
  const v = install.version;
  const fab = install.fabric;
  const sep = process.platform === 'win32' ? ';' : ':';
  const classpath = [...install.libraries, install.clientJar].join(sep);
  const natives = path.join(opts.gameDir, '.natives');
  const features = {
    has_custom_resolution: !!(opts.width && opts.height),
    is_quick_play_multiplayer: !!opts.joinServer,
  };
  const vars = {
    natives_directory: natives,
    launcher_name: 'granite-launcher',
    launcher_version: opts.launcherVersion || '0.1.0',
    classpath,
    classpath_separator: sep,
    library_directory: path.join(opts.root, 'libraries'),
    auth_player_name: session.name,
    version_name: fab.id || v.id,
    game_directory: opts.gameDir,
    assets_root: path.join(opts.root, 'assets'),
    assets_index_name: v.assetIndex.id,
    auth_uuid: session.uuid,
    auth_access_token: session.accessToken,
    clientid: '',
    auth_xuid: session.xuid || '0',
    user_type: 'msa',
    version_type: 'release',
    resolution_width: String(opts.width || ''),
    resolution_height: String(opts.height || ''),
    quickPlayMultiplayer: opts.joinServer || '',
  };

  const jvm = [
    `-Xmx${opts.memoryMb || 4096}M`,
    '-XX:+UseG1GC', '-XX:+UnlockExperimentalVMOptions', '-XX:G1NewSizePercent=20', '-XX:G1ReservePercent=20',
    '-XX:MaxGCPauseMillis=50', '-XX:G1HeapRegionSize=32M',
    '--sun-misc-unsafe-memory-access=allow',
  ];
  jvm.push(...collect(v.arguments.jvm, features).map((a) => substitute(a, vars)));
  if (fab.arguments && fab.arguments.jvm) jvm.push(...collect(fab.arguments.jvm, features).map((a) => substitute(a, vars)));
  if (install.logConfig) jvm.push(install.logConfig.argument.replace('${path}', install.logConfig.file));

  const game = collect(v.arguments.game, features).map((a) => substitute(a, vars));
  if (fab.arguments && fab.arguments.game) game.push(...collect(fab.arguments.game, features).map((a) => substitute(a, vars)));

  return { java: install.java, args: [...jvm, fab.mainClass, ...game], natives };
}

/** Starts the game. Returns the child process; output lines go to onLine. */
function launch(install, session, opts, onLine = () => {}) {
  const cmd = buildCommand(install, session, opts);
  fs.mkdirSync(opts.gameDir, { recursive: true });
  fs.mkdirSync(cmd.natives, { recursive: true });
  const child = spawn(cmd.java, cmd.args, { cwd: opts.gameDir, stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true });
  const split = (stream) => {
    let buf = '';
    stream.on('data', (d) => {
      buf += d.toString();
      const lines = buf.split(/\r?\n/); buf = lines.pop();
      // Never echo the access token anywhere.
      for (const l of lines) onLine(l.split(session.accessToken).join('<token>'));
    });
  };
  split(child.stdout); split(child.stderr);
  return child;
}

module.exports = { buildCommand, launch };
