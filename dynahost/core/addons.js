'use strict';
// Add-ons: plugins and mods from Modrinth, whole mod packs, the two plugins that let Bedrock players
// in (Geyser and Floodgate), and the island games (BentoBox). All fetched from their makers' own pages.
const fs = require('fs');
const os = require('os');
const path = require('path');
const { getJson, download } = require('./net');
const { unzip, listZip } = require('./zip');
const { compareVersions } = require('./software');
const { describeJar, fitFor, namesOf } = require('./jarinfo');

const MODRINTH = 'https://api.modrinth.com/v2';
const GEYSER = 'https://download.geysermc.org/v2/projects';
// A mod pack may only name files on these hosts (the rule of the pack format itself).
const PACK_HOSTS = ['cdn.modrinth.com', 'github.com', 'raw.githubusercontent.com', 'gitlab.com'];

// What the preview shows instead of asking Modrinth: a few well-known names, so the screen is not empty.
const EXAMPLES = {
  plugins: [
    ['luckperms', 'LuckPerms', 'Ranks and permissions: who may do what.', 'lucko', 9800000],
    ['essentialsx', 'EssentialsX', 'Homes, warps, kits and a hundred everyday commands.', 'EssentialsX', 7400000],
    ['worldedit', 'WorldEdit', 'Build and change huge areas with a few commands.', 'sk89q', 12100000],
    ['chunky', 'Chunky', 'Makes the world ahead of time so that exploring does not lag.', 'pop4959', 6900000],
    ['viaversion', 'ViaVersion', 'Lets players with a newer game than the server join.', 'ViaVersion', 8800000],
    ['simple-voice-chat', 'Simple Voice Chat', 'Talk to the players near you.', 'henkelmax', 30500000],
  ],
  mods: [
    ['lithium', 'Lithium', 'Makes the game run faster without changing how it plays.', 'jellysquid3', 45200000],
    ['fabric-api', 'Fabric API', 'What most Fabric mods need to work.', 'modmuss50', 98300000],
    ['fabric-language-kotlin', 'Fabric Language Kotlin', 'Lets Fabric mods written in Kotlin load.', 'FabricMC', 5948986],
    ['ferrite-core', 'FerriteCore', 'Uses less memory.', 'malte0811', 61700000],
    ['c2me-fabric', 'Concurrent Chunk Management Engine', 'Makes and loads the world on several processor cores.', 'ishland', 9400000],
    ['simple-voice-chat', 'Simple Voice Chat', 'Talk to the players near you.', 'henkelmax', 30500000],
    ['carpet', 'Carpet', 'Tools for technical players: counters, fake players, fixes.', 'gnembon', 5100000],
  ],
  packs: [
    ['adrenaserver', 'Adrenaserver', 'Server-side speed-ups only. Players join with a plain game.', 'Adrenaline', 1900000],
    ['cobblemon-fabric', 'Cobblemon Official Modpack', 'Catch, train and battle Pokémon in Minecraft.', 'Cobblemon', 7300000],
    ['better-mc-fabric', 'Better MC', 'Hundreds of mods: new biomes, dungeons, bosses.', 'SharkieFPS', 3200000],
  ],
};

class Addons {
  constructor(manager) {
    this.m = manager;
    this.demo = manager.demo;
    manager.addons = this;
  }

  folderOf(s) {
    const kind = this.m.software.get(s.meta.software).addons;
    if (!kind) throw new Error(`A ${this.m.software.get(s.meta.software).name} server takes no add-ons. Make a Paper server for plugins or a Fabric server for mods.`);
    return { kind, dir: path.join(s.dir, kind) };
  }

  loadersOf(s) {
    return this.m.software.get(s.meta.software).loaders;
  }

  /**
   * What is in the plugins or mods folder. For each file: what it says about itself (name, version,
   * kind), whether this server can load it, and, while the server runs, whether the server named it.
   */
  async list(id) {
    const s = this.m.get(id);
    const provider = this.m.software.get(s.meta.software);
    if (!provider.addons) return { kind: null, items: [] };
    const { kind, dir } = this.folderOf(s);
    const known = s.meta.addons || {};
    let names = [];
    try {
      names = fs.readdirSync(dir);
    } catch {
      names = [];
    }
    const items = [];
    for (const file of names.filter((n) => /\.jar(\.disabled)?$/i.test(n)).sort((a, b) => a.localeCompare(b))) {
      const base = file.replace(/\.disabled$/i, '');
      const noted = known[base] || {};
      const full = path.join(dir, file);
      const info = await describeJar(full);
      const enabled = !/\.disabled$/i.test(file);
      items.push({
        file,
        enabled,
        title: noted.title || info.name || base.replace(/\.jar$/i, ''),
        version: info.version || (noted.version && noted.version !== 'latest' ? noted.version : null),
        project: noted.project || null,
        size: fs.statSync(full).size,
        type: info.kind,
        madeFor: info.minecraft || null,
        problem: fitFor(info, s.meta.software, provider.name),
        names: namesOf(info, file),
        // true: the server named it when it started. false: it did not. null: not known (not running, or switched off).
        loaded: enabled && s.loaded && base in s.loaded ? s.loaded[base] : null,
      });
    }
    return { kind, items, running: s.state === 'running' };
  }

  /** Before the server starts: says in its console which add-ons are in it, and which cannot work. */
  async announce(s) {
    const provider = this.m.software.get(s.meta.software);
    s.loaded = null;
    if (!provider.addons) return;
    const { kind, items } = await this.list(s.meta.id);
    const word = kind === 'mods' ? 'mod' : 'plugin';
    const on = items.filter((a) => a.enabled);
    if (!items.length) {
      this.m.line(s, `DynaHost: there are no ${word}s in this server. Add some on the ${kind === 'mods' ? 'Mods' : 'Plugins'} tab.`, 'app');
      return;
    }
    this.m.line(s, `DynaHost: ${on.length} ${word}${on.length === 1 ? '' : 's'} in the "${kind}" folder${items.length > on.length ? ` (and ${items.length - on.length} switched off)` : ''}:`, 'app');
    for (const a of items) {
      const what = `${a.title}${a.version ? ' ' + a.version : ''} (${a.file})`;
      if (!a.enabled) this.m.line(s, `   off  ${what}`, 'app');
      else if (a.problem) this.m.line(s, `   !!   ${what}: ${a.problem}`, 'err');
      else this.m.line(s, `   on   ${what}${a.madeFor && kind === 'mods' ? ` · says it is for Minecraft ${a.madeFor}` : ''}`, 'app');
    }
  }

  /**
   * When the server is up: looks through what it wrote since it started for the name of each add-on,
   * and says which it loaded and which it never named.
   */
  async confirm(s) {
    const provider = this.m.software.get(s.meta.software);
    if (!provider.addons) return;
    const { kind, items } = await this.list(s.meta.id);
    const on = items.filter((a) => a.enabled);
    if (!on.length) return;
    const word = kind === 'mods' ? 'mod' : 'plugin';
    // Only what the server itself wrote counts, not DynaHost's own lines; and not a line that says
    // a file was skipped or could not be loaded, which names the file too.
    const said = s.lines
      .filter((l) => l.n > (s.startLine || 0) && (l.kind === 'out' || l.kind === 'err'))
      .map((l) => l.text)
      .filter((t) => !/skip|could not|cannot|can't|unable|failed|error|incompatible|invalid|unsupported|missing|not a (?:mod|plugin)/i.test(t));
    const esc = (n) => n.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const named = (a) =>
      a.names.some((n) => {
        const e = esc(n);
        const ways =
          kind === 'mods'
            ? // Fabric lists its mods as "- id version"; NeoForge's list has "Name Version (id)" or names the mod in brackets.
              [new RegExp(`^\\s*(?:\\\\--|\\|--|-)\\s+${e}(?:\\s|$)`, 'i'), new RegExp(`\\(${e}\\)|\\[${e}[\\]/]`, 'i')]
            : // Paper writes "[Name] Enabling Name v1.2" and "[Name] Loading server plugin Name v1.2".
              [new RegExp(`\\[${e}\\] (?:Enabling|Loading)`, 'i'), new RegExp(`(?:Enabling|Loading server plugin|Loading) ${e}(?:\\s|$)`, 'i')];
        return said.some((t) => ways.some((w) => w.test(t)));
      });
    s.loaded = {};
    const yes = [];
    const no = [];
    for (const a of on) {
      const ok = named(a);
      s.loaded[a.file] = ok;
      (ok ? yes : no).push(a);
    }
    if (yes.length) this.m.line(s, `DynaHost: the server loaded ${yes.length} ${word}${yes.length === 1 ? '' : 's'}: ${yes.map((a) => a.title).join(', ')}.`, 'app');
    // Forge and NeoForge do not always list their mods in the console, so silence proves nothing there.
    if (['neoforge', 'forge'].includes(s.meta.software)) {
      for (const a of no) if (!a.problem) s.loaded[a.file] = null;
    }
    for (const a of no) {
      if (s.loaded[a.file] === null) continue;
      this.m.line(s, `DynaHost: the server never named "${a.title}" (${a.file}), so it is most likely NOT loaded. ${a.problem || `Check that it is made for ${provider.name} ${s.meta.version}, and look above for a line that names it.`}`, 'err');
    }
    this.m.changed(s);
  }

  facets(type, s) {
    const f = [];
    if (type === 'packs') {
      f.push(['project_type:modpack'], ['categories:fabric', 'categories:forge', 'categories:neoforge'], ['server_side:required', 'server_side:optional']);
      return f;
    }
    const kind = this.folderOf(s).kind;
    f.push([kind === 'plugins' ? 'project_type:plugin' : 'project_type:mod']);
    f.push(this.loadersOf(s).map((l) => `categories:${l}`));
    if (s.meta.version) f.push([`versions:${s.meta.version}`]);
    if (kind === 'mods') f.push(['server_side:required', 'server_side:optional']);
    return f;
  }

  /** Searches Modrinth for add-ons that fit this server, or (type "packs") for mod packs. */
  async search(id, query, type) {
    const s = id ? this.m.get(id) : null;
    const kind = type === 'packs' ? 'packs' : this.folderOf(s).kind;
    if (this.demo) {
      const q = String(query || '').toLowerCase();
      const hits = EXAMPLES[kind].filter((e) => !q || (e[1] + e[2]).toLowerCase().includes(q)).map(([slug, title, description, author, downloads]) => ({ project: slug, slug, title, description, author, downloads, icon: null }));
      return { hits, example: true };
    }
    const url = `${MODRINTH}/search?limit=24&index=${query ? 'relevance' : 'downloads'}&query=${encodeURIComponent(query || '')}&facets=${encodeURIComponent(JSON.stringify(this.facets(kind, s)))}`;
    const data = await getJson(url);
    return { hits: (data.hits || []).map((h) => ({ project: h.project_id, slug: h.slug, title: h.title, description: h.description, author: h.author, downloads: h.downloads, icon: h.icon_url || null })), example: false };
  }

  /** The newest version of a project that fits the server. */
  async newest(project, loaders, gameVersion) {
    const q = `loaders=${encodeURIComponent(JSON.stringify(loaders))}${gameVersion ? `&game_versions=${encodeURIComponent(JSON.stringify([gameVersion]))}` : ''}`;
    const versions = await getJson(`${MODRINTH}/project/${encodeURIComponent(project)}/version?${q}`);
    if (!Array.isArray(versions) || !versions.length) return null;
    const release = versions.find((v) => v.version_type === 'release');
    return release || versions[0];
  }

  /** Whether one of DynaHost's two Fabric foundation mods is already in this server. */
  hasFabricDependency(s, project) {
    const dir = path.join(s.dir, 'mods');
    const matches = (file) => {
      const base = String(file).replace(/\.disabled$/i, '');
      return base === `${project}.jar` || base.startsWith(`${project}-`);
    };
    for (const [file, info] of Object.entries(s.meta.addons || {})) {
      if (((info && info.project === project) || matches(file)) && (fs.existsSync(path.join(dir, file)) || fs.existsSync(path.join(dir, file + '.disabled')))) return true;
    }
    try {
      return fs.readdirSync(dir).some(matches);
    } catch {
      return false;
    }
  }

  /**
   * Fabric mods commonly need these two foundation mods. Install only missing ones, and only for
   * Fabric: Forge and NeoForge use different dependency systems. A failed optional download is
   * reported in the console and retried later instead of making an offline server unusable.
   */
  async ensureFabricDependencies(s, { force = false } = {}) {
    if (s.meta.software !== 'fabric') return { installed: [], problems: [] };
    if (!force && Number(s.meta.fabricDependenciesRetryAt || 0) > Date.now()) return { installed: [], problems: [], deferred: true };
    const result = { installed: [], problems: [] };
    let failed = false;
    for (const item of [
      { project: 'fabric-api', title: 'Fabric API' },
      { project: 'fabric-language-kotlin', title: 'Fabric Language Kotlin' },
    ]) {
      if (this.hasFabricDependency(s, item.project)) continue;
      try {
        this.m.progress(s, `Installing ${item.title}`);
        const done = await this.install(s.meta.id, item.project, item.title);
        result.installed.push(...done.installed);
      } catch (e) {
        failed = true;
        result.problems.push(`${item.title}: ${e.message}`);
        this.m.line(s, `DynaHost could not install ${item.title}: ${e.message} It will try again later.`, 'warn');
      }
    }
    if (failed) s.meta.fabricDependenciesRetryAt = Date.now() + 300000;
    else delete s.meta.fabricDependenciesRetryAt;
    this.m.save(s);
    return result;
  }

  /** Installs a project and everything it says it needs. */
  async install(id, project, title) {
    const s = this.m.get(id);
    const { kind, dir } = this.folderOf(s);
    await fs.promises.mkdir(dir, { recursive: true });
    if (this.demo) {
      const file = `${String(project).replace(/[^a-z0-9-]/gi, '')}-1.0.0.jar`;
      await fs.promises.copyFile(this.m.software.standin, path.join(dir, file));
      this.remember(s, file, { project, title: title || project, version: '1.0.0' });
      return { installed: [title || project], restartNeeded: !!s.proc };
    }
    const done = [];
    const seen = new Set();
    const one = async (proj, name, depth) => {
      if (seen.has(proj) || depth > 4) return;
      seen.add(proj);
      const version = await this.newest(proj, this.loadersOf(s), s.meta.version);
      if (!version) {
        if (depth === 0) throw new Error(`"${name || proj}" has no version for ${this.m.software.get(s.meta.software).name} ${s.meta.version}.`);
        return;
      }
      const file = version.files.find((f) => f.primary) || version.files[0];
      if (!file || !/\.jar$/i.test(file.filename)) throw new Error(`"${name || proj}" does not come as a ${kind === 'plugins' ? 'plugin' : 'mod'} file.`);
      const safe = path.basename(file.filename);
      // An older file of the same project makes way.
      for (const [old, info] of Object.entries(s.meta.addons || {})) {
        if (info.project === proj && old !== safe) {
          await fs.promises.rm(path.join(dir, old), { force: true });
          await fs.promises.rm(path.join(dir, old + '.disabled'), { force: true });
          delete s.meta.addons[old];
        }
      }
      await download(file.url, path.join(dir, safe), { check: file.hashes && file.hashes.sha512 ? { sha512: file.hashes.sha512 } : null, onRetry: this.m.downloadRetry(s) });
      let shown = name;
      if (!shown) {
        try {
          shown = (await getJson(`${MODRINTH}/project/${encodeURIComponent(proj)}`)).title;
        } catch {
          shown = proj;
        }
      }
      this.remember(s, safe, { project: proj, title: shown, version: version.version_number });
      done.push(shown);
      for (const dep of version.dependencies || []) {
        if (dep.dependency_type === 'required' && dep.project_id) await one(dep.project_id, null, depth + 1);
      }
    };
    await one(project, title, 0);
    return { installed: done, restartNeeded: !!s.proc };
  }

  remember(s, file, info) {
    s.meta.addons = s.meta.addons || {};
    s.meta.addons[file] = info;
    this.m.save(s);
  }

  /** Switches an add-on off without deleting it (the file gets ".disabled" at its end), or on again. */
  async toggle(id, file, enabled) {
    const s = this.m.get(id);
    const { dir } = this.folderOf(s);
    const base = path.basename(String(file)).replace(/\.disabled$/i, '');
    const on = path.join(dir, base);
    const off = on + '.disabled';
    if (enabled && fs.existsSync(off)) await fs.promises.rename(off, on);
    else if (!enabled && fs.existsSync(on)) await fs.promises.rename(on, off);
    return { restartNeeded: !!s.proc };
  }

  async remove(id, file) {
    const s = this.m.get(id);
    const { dir } = this.folderOf(s);
    const base = path.basename(String(file)).replace(/\.disabled$/i, '');
    await fs.promises.rm(path.join(dir, base), { force: true });
    await fs.promises.rm(path.join(dir, base + '.disabled'), { force: true });
    if (s.meta.addons && s.meta.addons[base]) {
      delete s.meta.addons[base];
      this.m.save(s);
    }
    return { restartNeeded: !!s.proc };
  }

  /** Brings every add-on that came from Modrinth to its newest fitting version. Returns the names that changed. */
  async updateAll(id) {
    const s = this.m.get(id);
    const { dir } = this.folderOf(s);
    if (this.demo) return { updated: [], restartNeeded: false };
    const updated = [];
    for (const [file, info] of Object.entries({ ...(s.meta.addons || {}) })) {
      if (!info.project || info.fixed) continue;
      const version = await this.newest(info.project, this.loadersOf(s), s.meta.version).catch(() => null);
      if (!version || version.version_number === info.version) continue;
      const f = version.files.find((x) => x.primary) || version.files[0];
      const safe = path.basename(f.filename);
      const wasOff = fs.existsSync(path.join(dir, file + '.disabled'));
      await download(f.url, path.join(dir, safe), { check: f.hashes && f.hashes.sha512 ? { sha512: f.hashes.sha512 } : null, onRetry: this.m.downloadRetry(s) });
      if (safe !== file) {
        await fs.promises.rm(path.join(dir, file), { force: true });
        await fs.promises.rm(path.join(dir, file + '.disabled'), { force: true });
        delete s.meta.addons[file];
      }
      if (wasOff) await fs.promises.rename(path.join(dir, safe), path.join(dir, safe + '.disabled'));
      this.remember(s, safe, { ...info, version: version.version_number });
      updated.push(info.title);
    }
    return { updated, restartNeeded: updated.length > 0 && !!s.proc };
  }

  /**
   * Bedrock players (phones, consoles, Windows edition): on puts Geyser and Floodgate into the
   * plugins folder, off takes them out again. Their settings stay.
   */
  async setBedrock(s, on) {
    const provider = this.m.software.get(s.meta.software);
    if (on && !provider.bedrock) throw new Error(`Bedrock players need a Paper or Purpur server. This one is ${provider.name}.`);
    const dir = path.join(s.dir, 'plugins');
    const files = { geyser: 'Geyser-Spigot.jar', floodgate: 'floodgate-spigot.jar' };
    if (on) {
      await fs.promises.mkdir(dir, { recursive: true });
      for (const [project, file] of Object.entries(files)) {
        if (this.demo) await fs.promises.copyFile(this.m.software.standin, path.join(dir, file));
        else await download(`${GEYSER}/${project}/versions/latest/builds/latest/downloads/spigot`, path.join(dir, file), { onProgress: (d, t) => this.m.progress(s, `Downloading ${project === 'geyser' ? 'Geyser' : 'Floodgate'}`, d, t), onRetry: this.m.downloadRetry(s) });
        this.remember(s, file, { title: project === 'geyser' ? 'Geyser (lets Bedrock players in)' : 'Floodgate (Bedrock players need no Java account)', version: 'latest', fixed: true });
      }
    } else {
      for (const file of Object.values(files)) {
        await fs.promises.rm(path.join(dir, file), { force: true });
        await fs.promises.rm(path.join(dir, file + '.disabled'), { force: true });
        if (s.meta.addons) delete s.meta.addons[file];
      }
    }
    s.meta.bedrock = !!on;
    this.m.save(s);
    this.m.changed(s);
    return { bedrock: s.meta.bedrock, restartNeeded: !!s.proc };
  }

  async bedrock(id, on) {
    const s = this.m.get(id);
    try {
      return await this.setBedrock(s, on);
    } finally {
      if (s.state !== 'installing') this.m.progress(s, null);
    }
  }

  /** The island games: BentoBox and one of its game add-ons, from their release pages on GitHub. */
  async installIsland(s, addon) {
    const plugins = path.join(s.dir, 'plugins');
    const addons = path.join(plugins, 'BentoBox', 'addons');
    await fs.promises.mkdir(addons, { recursive: true });
    if (this.demo) {
      await fs.promises.copyFile(this.m.software.standin, path.join(plugins, 'BentoBox.jar'));
      await fs.promises.copyFile(this.m.software.standin, path.join(addons, `${addon}.jar`));
      this.remember(s, 'BentoBox.jar', { title: `BentoBox (runs ${addon})`, version: 'latest', fixed: true });
      return;
    }
    const fetchRelease = async (repo, dest) => {
      const rel = await getJson(`https://api.github.com/repos/BentoBoxWorld/${repo}/releases/latest`);
      const asset = (rel.assets || []).find((a) => /\.jar$/i.test(a.name) && !/sources|javadoc/i.test(a.name));
      if (!asset) throw new Error(`The newest release of ${repo} holds no file to install.`);
      await download(asset.browser_download_url, dest, { onProgress: (d, t) => this.m.progress(s, `Downloading ${repo}`, d, t), onRetry: this.m.downloadRetry(s) });
      return rel.tag_name;
    };
    const tag = await fetchRelease('BentoBox', path.join(plugins, 'BentoBox.jar'));
    await fetchRelease(addon, path.join(addons, `${addon}.jar`));
    this.remember(s, 'BentoBox.jar', { title: `BentoBox (runs ${addon})`, version: tag, fixed: true });
  }

  /** What a mod pack needs, read from Modrinth before a server is made for it. */
  async packPlan(project) {
    if (this.demo) return { project, versionId: 'demo', title: project, software: 'fabric', version: '1.21.4', packVersion: '1.0.0' };
    const versions = await getJson(`${MODRINTH}/project/${encodeURIComponent(project)}/version`);
    const fit = (Array.isArray(versions) ? versions : []).filter((v) => v.loaders.includes('fabric') || v.loaders.includes('forge') || v.loaders.includes('neoforge'));
    const pick = fit.find((v) => v.version_type === 'release') || fit[0];
    if (!pick) throw new Error('This pack is not made for Fabric, Forge or NeoForge, so DynaHost cannot run it.');
    const game = [...pick.game_versions].filter((v) => /^\d+(\.\d+){1,2}$/.test(v)).sort(compareVersions)[0];
    if (!game) throw new Error('This pack does not say which Minecraft version it is for.');
    const info = await getJson(`${MODRINTH}/project/${encodeURIComponent(project)}`);
    const file = pick.files.find((f) => f.primary) || pick.files[0];
    const software = pick.loaders.includes('fabric') ? 'fabric' : pick.loaders.includes('neoforge') ? 'neoforge' : 'forge';
    return { project: info.id, versionId: pick.id, title: info.title, software, version: game, packVersion: pick.version_number, url: file.url, sha512: file.hashes && file.hashes.sha512 };
  }

  /** Unpacks a mod pack into the server: its mods (those meant for a server) and its settings. */
  async applyPack(s) {
    const pack = s.meta.modpack;
    if (this.demo) {
      await fs.promises.mkdir(path.join(s.dir, 'mods'), { recursive: true });
      for (const n of ['fabric-api', 'lithium', 'ferrite-core']) {
        await fs.promises.copyFile(this.m.software.standin, path.join(s.dir, 'mods', `${n}-1.0.0.jar`));
        this.remember(s, `${n}-1.0.0.jar`, { title: n, version: '1.0.0', fixed: true });
      }
      return;
    }
    const tmp = await fs.promises.mkdtemp(path.join(os.tmpdir(), 'dynahost-pack-'));
    try {
      const archive = path.join(tmp, 'pack.mrpack');
      await download(pack.url, archive, { check: pack.sha512 ? { sha512: pack.sha512 } : null, onProgress: (d, t) => this.m.progress(s, `Downloading the pack ${pack.title}`, d, t), onRetry: this.m.downloadRetry(s) });
      const names = await listZip(archive);
      if (!names.includes('modrinth.index.json')) throw new Error('This is not a Modrinth mod pack.');
      await unzip(archive, tmp, (n) => (n === 'modrinth.index.json' ? 'index.json' : null));
      const index = JSON.parse(await fs.promises.readFile(path.join(tmp, 'index.json'), 'utf8'));
      const files = (index.files || []).filter((f) => !(f.env && f.env.server === 'unsupported'));
      const root = path.resolve(s.dir);
      let n = 0;
      for (const f of files) {
        const target = path.resolve(root, f.path);
        if (!target.startsWith(root + path.sep)) throw new Error(`The pack names a file outside the server's folder (${f.path}).`);
        const url = (f.downloads || []).find((u) => {
          try {
            return PACK_HOSTS.includes(new URL(u).host);
          } catch {
            return false;
          }
        });
        if (!url) throw new Error(`The pack names a file from a place packs may not fetch from (${f.path}).`);
        this.m.progress(s, `Downloading the pack's mods`, ++n, files.length);
        await download(url, target, { check: f.hashes && f.hashes.sha512 ? { sha512: f.hashes.sha512 } : null, onRetry: this.m.downloadRetry(s) });
        if (/^mods\/[^/]+\.jar$/i.test(f.path)) this.remember(s, path.basename(f.path), { title: path.basename(f.path).replace(/\.jar$/i, ''), version: pack.packVersion, fixed: true });
      }
      // The pack's own settings: those for everyone, then those for servers on top.
      for (const prefix of ['overrides/', 'server-overrides/']) {
        if (names.some((x) => x.startsWith(prefix))) await unzip(archive, s.dir, (x) => (x.startsWith(prefix) ? x.slice(prefix.length) : null));
      }
    } finally {
      await fs.promises.rm(tmp, { recursive: true, force: true });
    }
  }
}

module.exports = { Addons };
