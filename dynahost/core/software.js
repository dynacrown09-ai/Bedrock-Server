'use strict';
// The kinds of server DynaHost can set up, where each lists its versions, and where its file comes from.
// DynaHost carries no Minecraft server itself: each is fetched from its makers' own service.
const fs = require('fs');
const path = require('path');
const { getJson, download } = require('./net');

/** Newest first; "1.21.10" after "1.21.9", "26.1" after "1.21". */
function compareVersions(a, b) {
  const pa = String(a).split(/[.-]/).map((x) => (/^\d+$/.test(x) ? Number(x) : -1));
  const pb = String(b).split(/[.-]/).map((x) => (/^\d+$/.test(x) ? Number(x) : -1));
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pb[i] ?? 0) - (pa[i] ?? 0);
    if (d) return d;
  }
  return 0;
}

/** Releases only: "1.21.4" and "26.1.2", not "1.21.4-pre1", "25w14a" or "1.21-rc1". */
const isRelease = (v) => /^\d+(\.\d+){1,2}$/.test(String(v));

/** The Java a version of Minecraft needs. */
function javaFor(version) {
  const p = String(version).split('.').map(Number);
  if (!(p[0] >= 0)) return 21;
  if (p[0] >= 26) return 25;
  const minor = p[1] || 0;
  const patch = p[2] || 0;
  if (minor > 20 || (minor === 20 && patch >= 5)) return 21;
  if (minor >= 17) return 17;
  return 8;
}

/**
 * NeoForge counts its own way: "21.4.130" is for Minecraft 1.21.4, "21.0.167" for 1.21, and from
 * Minecraft 26 on the first three numbers are the game's ("26.1.2.7" is for 26.1.2, "26.1.0.3" for 26.1).
 */
function neoToMinecraft(build) {
  const p = String(build).replace(/-.*/, '').split('.');
  const a = Number(p[0]);
  if (!(a >= 20) || p.length < 3) return null;
  if (a >= 26) return `${p[0]}.${p[1]}${p.length > 3 && p[2] !== '0' ? '.' + p[2] : ''}`;
  return `1.${p[0]}${p[1] !== '0' ? '.' + p[1] : ''}`;
}

const FORGE_PROMOTIONS = 'https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json';

/** The Minecraft versions for which Forge publishes a promoted installer. */
function forgeVersions(data) {
  const promos = (data && data.promos) || {};
  const versions = Object.keys(promos).map((key) => {
    const m = /^(\d+\.\d+(?:\.\d+)?)-(?:latest|recommended)$/.exec(key);
    return m && isRelease(m[1]) ? m[1] : null;
  }).filter(Boolean);
  return [...new Set(versions)].sort(compareVersions);
}

/** Prefer Forge's recommended build, falling back to its latest build for a new Minecraft version. */
function forgeBuild(data, minecraft) {
  const promos = (data && data.promos) || {};
  const recommended = promos[`${minecraft}-recommended`];
  const latest = promos[`${minecraft}-latest`];
  const loader = recommended || latest;
  if (!loader || !/^[0-9A-Za-z.-]+$/.test(loader)) return null;
  return { build: `${minecraft}-${loader}`, channel: recommended ? 'recommended' : 'latest' };
}

function forgeInstallerUrl(build) {
  return `https://maven.minecraftforge.net/net/minecraftforge/forge/${build}/forge-${build}-installer.jar`;
}

const PROVIDERS = {
  paper: {
    name: 'Paper',
    about: 'Fast, and takes plugins. The best choice for most servers.',
    addons: 'plugins',
    loaders: ['paper', 'spigot', 'bukkit'],
    bedrock: true,
    async versions() {
      try {
        const data = await getJson('https://fill.papermc.io/v3/projects/paper');
        const all = Object.values(data.versions || {}).flat();
        if (all.length) return all.filter(isRelease).sort(compareVersions);
      } catch (e) {
        if (e.offline) throw e;
      }
      const old = await getJson('https://api.papermc.io/v2/projects/paper');
      return (old.versions || []).filter(isRelease).sort(compareVersions);
    },
    async resolve(version) {
      try {
        const builds = await getJson(`https://fill.papermc.io/v3/projects/paper/versions/${version}/builds`);
        const usable = (Array.isArray(builds) ? builds : []).filter((b) => b.downloads && b.downloads['server:default']);
        const stable = usable.filter((b) => String(b.channel).toUpperCase() === 'STABLE');
        const best = (stable.length ? stable : usable).sort((a, b) => b.id - a.id)[0];
        if (best) {
          const d = best.downloads['server:default'];
          return { url: d.url, check: d.checksums && d.checksums.sha256 ? { sha256: d.checksums.sha256 } : null, build: String(best.id) };
        }
      } catch (e) {
        if (e.offline) throw e;
      }
      const old = await getJson(`https://api.papermc.io/v2/projects/paper/versions/${version}/builds`);
      const list = (old.builds || []).sort((a, b) => b.build - a.build);
      const best = list.find((b) => b.channel === 'default') || list[0];
      if (!best) throw new Error(`Paper has no build for Minecraft ${version} yet.`);
      const file = best.downloads.application;
      return { url: `https://api.papermc.io/v2/projects/paper/versions/${version}/builds/${best.build}/downloads/${file.name}`, check: { sha256: file.sha256 }, build: String(best.build) };
    },
  },
  purpur: {
    name: 'Purpur',
    about: 'Paper with more switches to turn. Takes the same plugins.',
    addons: 'plugins',
    loaders: ['purpur', 'paper', 'spigot', 'bukkit'],
    bedrock: true,
    async versions() {
      const data = await getJson('https://api.purpurmc.org/v2/purpur');
      return (data.versions || []).filter(isRelease).sort(compareVersions);
    },
    async resolve(version) {
      const data = await getJson(`https://api.purpurmc.org/v2/purpur/${version}/latest`);
      return { url: `https://api.purpurmc.org/v2/purpur/${version}/latest/download`, check: null, build: String(data.build || 'latest') };
    },
  },
  fabric: {
    name: 'Fabric',
    about: 'For mods. DynaHost adds Fabric API and Fabric Language Kotlin; players need the same mods in their own game.',
    addons: 'mods',
    loaders: ['fabric'],
    bedrock: false,
    async versions() {
      const data = await getJson('https://meta.fabricmc.net/v2/versions/game');
      return data.filter((v) => v.stable && isRelease(v.version)).map((v) => v.version).sort(compareVersions);
    },
    async resolve(version) {
      const [loaders, installers] = await Promise.all([
        getJson(`https://meta.fabricmc.net/v2/versions/loader/${version}`),
        getJson('https://meta.fabricmc.net/v2/versions/installer'),
      ]);
      const loader = (loaders.find((l) => l.loader && l.loader.stable) || loaders[0] || {}).loader;
      const installer = installers.find((i) => i.stable) || installers[0];
      if (!loader || !installer) throw new Error(`Fabric has no loader for Minecraft ${version} yet.`);
      // The launcher and installer versions both affect the jar. Including both makes a Fabric
      // installer update replace an old cached launcher instead of keeping the broken one forever.
      return { url: `https://meta.fabricmc.net/v2/versions/loader/${version}/${loader.version}/${installer.version}/server/jar`, check: null, build: `${loader.version}+${installer.version}` };
    },
  },
  neoforge: {
    name: 'NeoForge',
    about: 'For the big mod packs. Players need the same mods in their own game.',
    addons: 'mods',
    loaders: ['neoforge'],
    bedrock: false,
    installer: true,
    async all() {
      const data = await getJson('https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge');
      return (data.versions || []).map((v) => ({ build: v, mc: neoToMinecraft(v), beta: /-/.test(v) })).filter((x) => x.mc);
    },
    async versions() {
      const all = await this.all();
      return [...new Set(all.map((x) => x.mc))].sort(compareVersions);
    },
    async resolve(version) {
      const mine = (await this.all()).filter((x) => x.mc === version);
      if (!mine.length) throw new Error(`NeoForge has no build for Minecraft ${version} yet.`);
      const byBuild = (a, b) => compareVersions(a.build.replace(/-.*/, ''), b.build.replace(/-.*/, ''));
      const stable = mine.filter((x) => !x.beta).sort(byBuild);
      const best = (stable.length ? stable : mine.sort(byBuild))[0].build;
      return { url: `https://maven.neoforged.net/releases/net/neoforged/neoforge/${best}/neoforge-${best}-installer.jar`, check: null, build: best };
    },
  },
  forge: {
    name: 'Forge',
    about: 'Classic Forge for mods. Players need the same Forge version and mods in their own game.',
    addons: 'mods',
    loaders: ['forge'],
    bedrock: false,
    installer: true,
    async versions() {
      return forgeVersions(await getJson(FORGE_PROMOTIONS));
    },
    async resolve(version) {
      const selected = forgeBuild(await getJson(FORGE_PROMOTIONS), version);
      if (!selected) throw new Error(`Forge has no promoted build for Minecraft ${version}.`);
      return { url: forgeInstallerUrl(selected.build), check: null, build: selected.build };
    },
  },
  vanilla: {
    name: 'Vanilla',
    about: 'Minecraft as Mojang makes it. No plugins, no mods.',
    addons: null,
    loaders: [],
    bedrock: false,
    async versions() {
      const data = await getJson('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json');
      return data.versions.filter((v) => v.type === 'release').map((v) => v.id);
    },
    async resolve(version) {
      const data = await getJson('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json');
      const entry = data.versions.find((v) => v.id === version);
      if (!entry) throw new Error(`Mojang lists no Minecraft ${version}.`);
      const meta = await getJson(entry.url);
      const server = meta.downloads && meta.downloads.server;
      if (!server) throw new Error(`Mojang offers no server for Minecraft ${version}.`);
      return { url: server.url, check: { sha1: server.sha1 }, build: 'release' };
    },
  },
  custom: {
    name: 'Your own file',
    about: 'A server .jar you already have. You put it in the server\'s folder yourself.',
    addons: 'plugins',
    loaders: ['paper', 'spigot', 'bukkit'],
    bedrock: false,
    async versions() {
      return [];
    },
    async resolve() {
      return null;
    },
  },
};

// What the preview shows where there is no internet: the lists as they looked when it was written.
const DEMO_VERSIONS = {
  paper: ['26.4.1', '26.4', '26.1.2', '1.21.11', '1.21.8', '1.21.4', '1.20.6', '1.20.4', '1.19.4', '1.18.2', '1.16.5'],
  purpur: ['26.4.1', '26.1.2', '1.21.11', '1.21.8', '1.21.4', '1.20.6', '1.19.4'],
  fabric: ['26.4.1', '26.4', '26.1.2', '1.21.11', '1.21.8', '1.21.4', '1.20.6', '1.20.1'],
  neoforge: ['26.4.1', '26.1.2', '1.21.11', '1.21.8', '1.21.4', '1.21.1', '1.20.6', '1.20.4'],
  forge: ['26.4.1', '26.1.2', '1.21.11', '1.21.8', '1.21.4', '1.21.1', '1.20.1', '1.20.4', '1.16.5'],
  vanilla: ['26.4.1', '26.4', '26.1.2', '1.21.11', '1.21.8', '1.21.4', '1.20.6', '1.19.4'],
  custom: [],
};

class Software {
  constructor({ home, demo }) {
    this.cacheDir = path.join(home, 'downloads');
    this.demo = !!demo;
    this.standin = path.join(__dirname, 'demo', 'standin-server.jar');
    this.lists = new Map();
  }

  list() {
    return Object.entries(PROVIDERS).map(([id, p]) => ({ id, name: p.name, about: p.about, addons: p.addons, bedrock: p.bedrock }));
  }

  get(id) {
    const p = PROVIDERS[id];
    if (!p) throw new Error(`There is no kind of server called "${id}".`);
    return p;
  }

  /**
   * The versions of one kind, newest first. Asked of the internet at most every ten minutes; with
   * no internet, the list kept from the last time is given, marked as old.
   */
  async versions(id) {
    this.get(id);
    if (this.demo) return { versions: DEMO_VERSIONS[id] || [], cached: false };
    const now = Date.now();
    const known = this.lists.get(id);
    if (known && now - known.at < 600000) return { versions: known.versions, cached: false };
    const file = path.join(this.cacheDir, `versions-${id}.json`);
    try {
      const versions = await PROVIDERS[id].versions();
      this.lists.set(id, { at: now, versions });
      await fs.promises.mkdir(this.cacheDir, { recursive: true });
      await fs.promises.writeFile(file, JSON.stringify({ at: now, versions }));
      return { versions, cached: false };
    } catch (e) {
      try {
        const kept = JSON.parse(await fs.promises.readFile(file, 'utf8'));
        return { versions: kept.versions, cached: true, problem: e.message };
      } catch {
        throw e;
      }
    }
  }

  /** The jars already downloaded: a server of such a version can be made with no internet. */
  cachedJar(id, version) {
    return path.join(this.cacheDir, `${id}-${version}.jar`);
  }

  /** Puts the server's file at dest. Downloaded once for each kind and version, then copied. */
  async fetch(id, version, dest, onProgress, onRetry) {
    const provider = this.get(id);
    if (id === 'custom') return { build: 'own' };
    if (this.demo) {
      // The preview never fetches a real server: it runs the stand-in, which only talks like one.
      for (let i = 1; i <= 10; i++) {
        await new Promise((r) => setTimeout(r, 60));
        if (onProgress) onProgress(i * 5000000, 50000000);
      }
      await fs.promises.mkdir(path.dirname(dest), { recursive: true });
      await fs.promises.copyFile(this.standin, dest);
      return { build: 'stand-in' };
    }
    const kept = this.cachedJar(id, version);
    let build = 'kept';
    let fresh = null;
    try {
      fresh = await provider.resolve(version);
    } catch (e) {
      if (!fs.existsSync(kept)) throw e;
    }
    const buildFile = kept + '.build';
    const have = fs.existsSync(kept) ? (fs.existsSync(buildFile) ? fs.readFileSync(buildFile, 'utf8') : '?') : null;
    if (fresh && have !== fresh.build) {
      await download(fresh.url, kept, { check: fresh.check, onProgress, onRetry });
      await fs.promises.writeFile(buildFile, fresh.build);
      build = fresh.build;
    } else if (have) {
      build = have;
    }
    await fs.promises.mkdir(path.dirname(dest), { recursive: true });
    await fs.promises.copyFile(kept, dest);
    return { build };
  }
}

module.exports = { Software, PROVIDERS, FORGE_PROMOTIONS, compareVersions, isRelease, javaFor, neoToMinecraft, forgeVersions, forgeBuild, forgeInstallerUrl };
