'use strict';
// What a mod or plugin file says about itself: its name, its version, and what kind of server it is
// made for. Every such file carries a small note inside it; this reads that note, nothing else.
const fs = require('fs');
const path = require('path');
const { readFromZip } = require('./zip');

const NOTES = ['fabric.mod.json', 'quilt.mod.json', 'META-INF/neoforge.mods.toml', 'META-INF/mods.toml', 'paper-plugin.yml', 'plugin.yml', 'bungee.yml', 'velocity-plugin.json'];
const KIND_NAMES = { fabric: 'a Fabric mod', quilt: 'a Quilt mod', neoforge: 'a NeoForge mod', forge: 'a Forge mod', plugin: 'a plugin for Paper, Purpur or Spigot', proxy: 'a plugin for a proxy (BungeeCord or Velocity), not for a game server' };
// Which kinds each kind of server can load.
const TAKES = { paper: ['plugin'], purpur: ['plugin'], custom: ['plugin', 'fabric', 'neoforge', 'forge', 'quilt'], fabric: ['fabric'], neoforge: ['neoforge'], forge: ['forge'], vanilla: [] };

const cache = new Map();

const toml = (text, key) => {
  const m = new RegExp(`^\\s*${key}\\s*=\\s*["']([^"'\\n]*)["']`, 'm').exec(text);
  return m && !m[1].includes('${') ? m[1] : null;
};
const yml = (text, key) => {
  const m = new RegExp(`^${key}:\\s*["']?([^"'#\\r\\n]+)`, 'm').exec(text);
  return m ? m[1].trim() : null;
};

function read(found) {
  if (found['fabric.mod.json']) {
    try {
      // Some mods have line breaks inside their description, which strict JSON does not allow.
      const j = JSON.parse(found['fabric.mod.json'].replace(/[\r\n\t]+/g, ' '));
      const mc = j.depends && j.depends.minecraft;
      return { kind: 'fabric', id: j.id || null, name: j.name || j.id || null, version: j.version && !String(j.version).includes('${') ? String(j.version) : null, minecraft: mc ? [].concat(mc).join(' or ') : null, clientOnly: j.environment === 'client' };
    } catch {
      return { kind: 'fabric', id: null, name: null, version: null };
    }
  }
  if (found['META-INF/neoforge.mods.toml'] || found['META-INF/mods.toml']) {
    const neo = !!found['META-INF/neoforge.mods.toml'];
    const t = found['META-INF/neoforge.mods.toml'] || found['META-INF/mods.toml'];
    return { kind: neo ? 'neoforge' : 'forge', id: toml(t, 'modId'), name: toml(t, 'displayName') || toml(t, 'modId'), version: toml(t, 'version') };
  }
  if (found['quilt.mod.json']) {
    try {
      const q = JSON.parse(found['quilt.mod.json'].replace(/[\r\n\t]+/g, ' ')).quilt_loader || {};
      return { kind: 'quilt', id: q.id || null, name: (q.metadata && q.metadata.name) || q.id || null, version: q.version || null };
    } catch {
      return { kind: 'quilt', id: null, name: null, version: null };
    }
  }
  const plugin = found['paper-plugin.yml'] || found['plugin.yml'];
  if (plugin) return { kind: 'plugin', id: yml(plugin, 'name'), name: yml(plugin, 'name'), version: yml(plugin, 'version'), minecraft: yml(plugin, 'api-version') };
  if (found['bungee.yml'] || found['velocity-plugin.json']) return { kind: 'proxy', id: null, name: null, version: null };
  return { kind: 'unknown', id: null, name: null, version: null };
}

/** What the file is. Never fails: a file that cannot be read is "unknown". Remembered until the file changes. */
async function describeJar(file) {
  let st;
  try {
    st = await fs.promises.stat(file);
  } catch {
    return { kind: 'unknown' };
  }
  const key = `${file}|${st.size}|${st.mtimeMs}`;
  if (cache.has(key)) return cache.get(key);
  let info;
  try {
    info = read(await readFromZip(file, NOTES));
  } catch {
    info = { kind: 'broken', id: null, name: null, version: null };
  }
  if (cache.size > 2000) cache.clear();
  cache.set(key, info);
  return info;
}

/** Whether a server of this kind can load the file, and if not, why, in plain words. */
function fitFor(info, software, softwareName) {
  if (info.kind === 'broken') return 'This file is damaged or is not a .jar: the server cannot load it. Download it again.';
  if (info.kind === 'unknown') return null;
  if (info.clientOnly) return 'This mod is for the player\'s own game only (shaders, maps and the like). A server does not load it: each player puts it in their own game.';
  const takes = TAKES[software] || [];
  if (takes.includes(info.kind)) return null;
  const want = software === 'fabric' ? 'Fabric mods' : software === 'neoforge' ? 'NeoForge mods' : software === 'forge' ? 'Forge mods' : software === 'vanilla' ? 'no add-ons at all' : 'plugins';
  return `This is ${KIND_NAMES[info.kind] || 'something else'}. A ${softwareName} server loads ${want}, so it will not load this file.`;
}

/** The words by which a server would name this add-on in its console. */
function namesOf(info, file) {
  const base = path.basename(file).replace(/\.jar(\.disabled)?$/i, '');
  const short = base.replace(/[-_ +]?(v?\d+(\.\d+)+.*|mc\d.*|fabric|neoforge|forge|paper|spigot|bukkit)$/i, '').replace(/[-_ ]+$/, '');
  return [...new Set([info.id, info.name, short].filter((x) => x && String(x).length >= 3).map(String))];
}

module.exports = { describeJar, fitFor, namesOf };
