'use strict';
// The servers themselves: making one, starting and stopping it, its console, and noticing what goes wrong.
const fs = require('fs');
const os = require('os');
const net = require('net');
const path = require('path');
const crypto = require('crypto');
const { spawn, execFile } = require('child_process');
const { EventEmitter } = require('events');
const { Software, javaFor, compareVersions } = require('./software');
const { Java } = require('./java');
const { readProps, writeProps } = require('./props');
const { lanAddress } = require('./net');

const KEEP_LINES = 1500;

/** What a new server can be set up as with one click. */
const PRESETS = [
  { id: 'survival', name: 'Survival', about: 'The normal game: gather, build, survive.', props: {} },
  { id: 'creative', name: 'Creative', about: 'Everyone can fly and has every block.', props: { gamemode: 'creative' } },
  { id: 'hardcore', name: 'Hardcore', about: 'Hard difficulty, and one life only.', props: { hardcore: 'true', difficulty: 'hard' } },
  { id: 'peaceful', name: 'Peaceful', about: 'No monsters. Good for building together.', props: { difficulty: 'peaceful' } },
  { id: 'flat', name: 'Flat world', about: 'An endless flat plain to build on, in creative.', props: { gamemode: 'creative', 'level-type': 'flat', 'generate-structures': 'false' } },
  { id: 'skyblock', name: 'SkyBlock', about: 'Start on a tiny island in the sky. Players type /island.', island: { addon: 'BSkyBlock', command: '/island' } },
  { id: 'oneblock', name: 'OneBlock', about: 'One block that never runs out. Players type /ob.', island: { addon: 'AOneBlock', command: '/ob' } },
  { id: 'acidisland', name: 'AcidIsland', about: 'An island in a sea of acid. Players type /ai.', island: { addon: 'AcidIsland', command: '/ai' } },
  { id: 'caveblock', name: 'CaveBlock', about: 'Life underground, with no sky at all. Players type /cave.', island: { addon: 'CaveBlock', command: '/cave' } },
];

/** What the last lines of a console mean, in plain words. The first rule that fits wins. */
const TROUBLE = [
  [/FAILED TO BIND TO PORT|Address already in use|BindException/i, 'Another program is already using this server\'s port. Stop the other server, or give this one a different port in Settings.'],
  [/OutOfMemoryError|GC overhead limit exceeded/i, 'The server ran out of memory. Give it more memory in Settings, or remove some add-ons.'],
  [/Could not reserve enough space|Invalid maximum heap size|insufficient memory for the Java Runtime/i, 'This computer could not hand over as much memory as the server is set to use. Lower the memory in Settings.'],
  [/UnsupportedClassVersionError|compiled by a more recent version of the Java Runtime|requires running the server with Java|Unsupported Java detected|Java \d+ or (?:higher|newer|above) is required/i, 'This server needs a different version of Java. Choose another Java in Settings (newer Minecraft needs newer Java).'],
  [/You need to agree to the EULA/i, 'Minecraft\'s rules of use (the EULA) have not been accepted for this server. Accept them in Settings.'],
  [/session\.lock|already locked|is the server already running/i, 'The world is in use by another running copy of this server. Close the other one first.'],
  [/Unable to access jarfile|no main manifest attribute|Could not find or load main class/i, 'The server\'s own file is missing or is not a server. Use "Download again" in Settings, or put the right .jar in the server\'s folder.'],
  [/Incompatible mods? found|Mod resolution (?:failed|encountered)|Missing or unsupported mandatory dependencies|requires (?:any )?version .* of .*, which is missing/i, 'A mod does not fit: it is made for another version, or a mod it needs is missing. The lines above name it. Switch it off under Add-ons.'],
  [/Could not load '?plugins[\\/]|Error occurred while enabling|UnknownDependencyException|InvalidPluginException/i, 'A plugin could not be loaded. The lines above name it. Switch it off under Add-ons, or get the version made for this Minecraft.'],
  [/Failed to load level|Exception reading .*level\.dat|Failed to load datapacks|corrupt/i, 'The world could not be read: it may be damaged. Put back a backup under Backups.'],
  [/Failed to setup fabric server|launchermeta\.mojang\.com|SocketTimeoutException/i, 'Fabric could not reach Mojang. Check your VPN, proxy or firewall, or try another network; Java must be allowed to use your configured proxy.'],
  [/Failed to download|UnknownHostException|Could not resolve host|Connection timed out/i, 'The server wanted to fetch something from the internet and could not. Check the connection and start it again.'],
];

function diagnose(lines, code) {
  const tail = lines.slice(-200).map((l) => l.text).join('\n');
  for (const [pattern, advice] of TROUBLE) if (pattern.test(tail)) return advice;
  return `The server stopped by itself${code == null ? '' : ` (exit code ${code})`}. The last lines of the console say what happened.`;
}

function portFree(port, host = '0.0.0.0') {
  return new Promise((resolve) => {
    const probe = net.createServer();
    probe.once('error', () => resolve(false));
    probe.once('listening', () => probe.close(() => resolve(true)));
    probe.listen(port, host);
  });
}

/** How much memory a running program holds, in megabytes; 0 when it cannot be told. */
function memoryOf(pid) {
  return new Promise((resolve) => {
    if (process.platform === 'win32') {
      execFile('tasklist', ['/FI', `PID eq ${pid}`, '/FO', 'CSV', '/NH'], { windowsHide: true, timeout: 8000 }, (err, out) => {
        if (err) return resolve(0);
        const cells = String(out).trim().split('","');
        const kb = Number((cells[cells.length - 1] || '').replace(/[^\d]/g, ''));
        resolve(kb ? Math.round(kb / 1024) : 0);
      });
    } else {
      fs.readFile(`/proc/${pid}/status`, 'utf8', (err, text) => {
        const m = !err && /VmRSS:\s+(\d+)/.exec(text);
        resolve(m ? Math.round(Number(m[1]) / 1024) : 0);
      });
    }
  });
}

const clean = (s) => String(s).replace(/\x1b\[[0-9;?]*[A-Za-z]/g, '').replace(/[\x00-\x08\x0b-\x1f\x7f]/g, '');

class Manager extends EventEmitter {
  constructor({ home, demo = false, javaPath = null } = {}) {
    super();
    this.home = home;
    this.demo = demo;
    this.root = path.join(home, 'servers');
    this.backupRoot = path.join(home, 'backups');
    fs.mkdirSync(this.root, { recursive: true });
    fs.mkdirSync(this.backupRoot, { recursive: true });
    this.software = new Software({ home, demo });
    this.java = new Java({ home, forced: javaPath });
    this.servers = new Map();
    this.load();
  }

  load() {
    for (const e of fs.readdirSync(this.root, { withFileTypes: true })) {
      if (!e.isDirectory()) continue;
      const dir = path.join(this.root, e.name);
      try {
        const meta = JSON.parse(fs.readFileSync(path.join(dir, 'dynahost.json'), 'utf8'));
        meta.id = e.name;
        this.servers.set(e.name, this.fresh(meta, dir));
      } catch {
        // A folder that is not one of DynaHost's servers is left alone.
      }
    }
  }

  fresh(meta, dir) {
    return { meta, dir, state: meta.installed ? 'stopped' : 'broken', lines: [], seq: 0, proc: null, players: new Set(), startedAt: 0, job: null, problem: meta.installed ? null : 'Setting this server up was not finished. Use "Download again" in Settings.', crashes: [], wantStop: false, partial: '' };
  }

  get(id) {
    const s = this.servers.get(id);
    if (!s) throw new Error('This server is not there any more.');
    return s;
  }

  save(s) {
    fs.writeFileSync(path.join(s.dir, 'dynahost.json'), JSON.stringify(s.meta, null, 2));
  }

  /** Everything the screen needs to know about one server. */
  view(s) {
    const provider = this.software.get(s.meta.software);
    const preset = PRESETS.find((p) => p.id === s.meta.preset);
    return {
      ...s.meta,
      softwareName: provider.name,
      addonKind: provider.addons,
      canBedrock: provider.bedrock,
      presetName: preset ? preset.name : null,
      playCommand: preset && preset.island ? preset.island.command : null,
      state: s.state,
      problem: s.problem,
      job: s.job,
      players: [...s.players].sort(),
      loadedCount: s.loaded ? Object.values(s.loaded).filter(Boolean).length : -1,
      startedAt: s.startedAt,
      folder: s.dir,
      javaNeeded: s.meta.java || javaFor(s.meta.version),
      lan: lanAddress(),
    };
  }

  list() {
    return [...this.servers.values()].sort((a, b) => a.meta.created - b.meta.created).map((s) => this.view(s));
  }

  changed(s) {
    this.emit('event', { type: 'server', id: s.meta.id, server: this.view(s) });
  }

  setState(s, state, problem = null) {
    s.state = state;
    s.problem = problem;
    this.changed(s);
  }

  line(s, text, kind = 'out') {
    const entry = { n: ++s.seq, text, kind };
    s.lines.push(entry);
    if (s.lines.length > KEEP_LINES) s.lines.splice(0, s.lines.length - KEEP_LINES);
    this.emit('event', { type: 'line', id: s.meta.id, line: entry });
  }

  progress(s, text, done = 0, total = 0) {
    s.job = text ? { text, done, total } : null;
    this.changed(s);
  }

  /** A note for the console when a download broke off and is carrying on by itself. */
  downloadRetry(s) {
    return (message) => this.line(s, `${message} — carrying on where it stopped…`, 'app');
  }

  maxRam() {
    return Math.max(1024, Math.floor(os.totalmem() / 1048576) - 1024);
  }

  /** The first port from 25565 on that no server of DynaHost's has. */
  nextPort() {
    const taken = new Set([...this.servers.values()].flatMap((s) => [s.meta.port]));
    let port = 25565;
    while (taken.has(port)) port++;
    return port;
  }

  checkOptions(o, existing) {
    const name = String(o.name || '').trim().slice(0, 40);
    if (!name) throw new Error('Give the server a name.');
    const provider = this.software.get(o.software);
    const version = String(o.version || '').trim();
    if (o.software !== 'custom' && !/^\d+(\.\d+){1,2}$/.test(version)) throw new Error('Choose a Minecraft version.');
    const ram = Math.round(Number(o.ram));
    if (!(ram >= 512)) throw new Error('A server needs at least 512 MB of memory.');
    if (ram > this.maxRam()) throw new Error(`This computer can spare at most ${this.maxRam()} MB for a server.`);
    const port = Math.round(Number(o.port));
    if (!(port >= 1024 && port <= 65535)) throw new Error('The port must be a number from 1024 to 65535.');
    for (const other of this.servers.values()) {
      if (other !== existing && other.meta.port === port) throw new Error(`Port ${port} is already the port of "${other.meta.name}". Choose another.`);
    }
    return { name, provider, version, ram, port };
  }

  /** Whether a one-click setup can be had for this kind and version, and if not, why. */
  presetProblem(presetId, software, version) {
    const preset = PRESETS.find((p) => p.id === presetId);
    if (!preset) return 'There is no such setup.';
    if (!preset.island) return null;
    if (software !== 'paper' && software !== 'purpur') return `${preset.name} needs a Paper or Purpur server.`;
    if (compareVersions(version, '26.1') > 0) return `${preset.name} needs Minecraft 26.1 or newer: the add-on it is made of (BentoBox) is only kept up for those.`;
    return null;
  }

  /**
   * Makes a new server. Comes back at once with the server in the state "installing"; the files
   * arrive in the background, and the state turns to "stopped" (ready) or "broken" (with the reason).
   */
  create(o) {
    const { name, version, ram, port } = this.checkOptions(o, null);
    if (o.eula !== true) throw new Error('A Minecraft server may only be run by someone who accepts Minecraft\'s rules of use (the EULA). Tick the box to accept them.');
    const presetId = o.preset || 'survival';
    const problem = this.presetProblem(presetId, o.software, version);
    if (problem) throw new Error(problem);
    const slug = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 24) || 'server';
    const id = `${slug}-${crypto.randomBytes(3).toString('hex')}`;
    const dir = path.join(this.root, id);
    fs.mkdirSync(dir, { recursive: true });
    const meta = { id, name, software: o.software, version, build: null, ram, port, preset: presetId, bedrock: false, bedrockPort: 19132, autoRestart: true, java: o.software === 'custom' ? Number(o.java) || 21 : null, jar: 'server.jar', created: Date.now(), installed: false };
    if (o.modpack) meta.modpack = o.modpack;
    const s = this.fresh(meta, dir);
    s.state = 'installing';
    s.problem = null;
    this.servers.set(id, s);
    this.save(s);
    fs.writeFileSync(path.join(dir, 'eula.txt'), `# Accepted in DynaHost on ${new Date().toISOString()} (https://aka.ms/MinecraftEULA)\neula=true\n`);
    const preset = PRESETS.find((p) => p.id === presetId);
    const props = { 'server-port': port, motd: name, ...(preset.props || {}) };
    if (props['level-type'] === 'flat' && compareVersions(version, '1.19') > 0) props['level-type'] = 'FLAT';
    if (o.seed) props['level-seed'] = String(o.seed).slice(0, 64);
    if (o.maxPlayers) props['max-players'] = Math.max(1, Math.min(500, Math.round(Number(o.maxPlayers)) || 20));
    writeProps(dir, props);
    s.installing = this.install(s, { bedrock: !!o.bedrock }).catch(() => {});
    return this.view(s);
  }

  /** Fetches whatever the server needs. Also the way to mend a server whose setup broke off. */
  async install(s, { bedrock = false } = {}) {
    const { meta, dir } = s;
    this.setState(s, 'installing');
    try {
      const provider = this.software.get(meta.software);
      if (meta.software !== 'custom') {
        const target = provider.installer && !this.demo ? path.join(dir, 'installer.jar') : path.join(dir, 'server.jar');
        this.progress(s, `Downloading ${provider.name} ${meta.version}`);
        const got = await this.software.fetch(meta.software, meta.version, target, (done, total) => this.progress(s, `Downloading ${provider.name} ${meta.version}`, done, total), this.downloadRetry(s));
        meta.build = got.build;
        if (provider.installer && !this.demo) await this.runInstaller(s);
      }
      await this.ensureFabricVanilla(s);
      if (!this.demo) {
        const feature = meta.java || javaFor(meta.version);
        this.progress(s, `Getting Java ${feature} ready`);
        await this.java.ensure(feature, (done, total) => this.progress(s, `Downloading Java ${feature}`, done, total), this.downloadRetry(s));
      }
      if (meta.modpack && this.addons) {
        this.progress(s, `Unpacking ${meta.modpack.title}`);
        await this.addons.applyPack(s);
      }
      if (meta.software === 'fabric' && this.addons) {
        this.progress(s, 'Preparing Fabric API and Fabric Language Kotlin');
        await this.addons.ensureFabricDependencies(s, { force: true });
      }
      const preset = PRESETS.find((p) => p.id === meta.preset);
      if (preset && preset.island && this.addons) {
        this.progress(s, `Setting up ${preset.name}`);
        await this.addons.installIsland(s, preset.island.addon);
      }
      if (bedrock && this.addons) {
        this.progress(s, 'Setting up Bedrock players');
        await this.addons.setBedrock(s, true);
      }
      meta.installed = true;
      this.save(s);
      s.job = null;
      this.setState(s, 'stopped');
    } catch (e) {
      s.job = null;
      this.line(s, `Setting up failed: ${e.message}`, 'err');
      this.setState(s, 'broken', e.message);
      throw e;
    }
  }

  /**
   * Fabric's launcher normally asks Mojang for the vanilla server itself. Some networks can reach
   * DynaHost's services but not that direct Java connection. Put the vanilla jar where Fabric
   * expects it, using DynaHost's own verified downloader, so setup does not depend on that request.
   */
  async ensureFabricVanilla(s) {
    if (this.demo || s.meta.software !== 'fabric') return null;
    const dest = path.resolve(s.dir, '.fabric', 'server', `${s.meta.version}-server.jar`);
    if (fs.existsSync(dest) && fs.statSync(dest).size > 0) return dest;
    this.progress(s, `Downloading Minecraft ${s.meta.version} for Fabric`);
    await this.software.fetch(
      'vanilla',
      s.meta.version,
      dest,
      (done, total) => this.progress(s, `Downloading Minecraft ${s.meta.version} for Fabric`, done, total),
      this.downloadRetry(s),
    );
    return dest;
  }

  /** The argument file written by a modern Forge or NeoForge server installer. */
  loaderArgsFile(s) {
    const { meta, dir } = s;
    const group = meta.software === 'forge' ? 'net/minecraftforge/forge' : 'net/neoforged/neoforge';
    const file = `libraries/${group}/${meta.build}/${process.platform === 'win32' ? 'win_args.txt' : 'unix_args.txt'}`;
    return { file, full: path.join(dir, file) };
  }

  /** Forge and NeoForge come as installers that build the server in their folder. */
  async runInstaller(s) {
    const { meta, dir } = s;
    const provider = this.software.get(meta.software);
    const feature = meta.java || javaFor(meta.version);
    this.progress(s, `Getting Java ${feature} ready`);
    const java = await this.java.ensure(feature, (done, total) => this.progress(s, `Downloading Java ${feature}`, done, total), this.downloadRetry(s));
    this.progress(s, `${provider.name} is building the server (a few minutes)`);
    await new Promise((resolve, reject) => {
      const child = spawn(java, ['-jar', 'installer.jar', '--installServer'], { cwd: dir, windowsHide: true });
      let tail = '';
      const take = (d) => {
        tail = (tail + d).slice(-4000);
        const lines = String(d).split(/\r?\n/).map(clean).filter(Boolean);
        if (lines.length) this.progress(s, `${provider.name}: ${lines[lines.length - 1].slice(0, 80)}`);
      };
      child.stdout.on('data', take);
      child.stderr.on('data', take);
      child.on('error', reject);
      child.on('exit', (code) => (code === 0 ? resolve() : reject(new Error(`The ${provider.name} installer failed: ${clean(tail).trim().split('\n').slice(-3).join(' ')}`))));
    });
    await fs.promises.rm(path.join(dir, 'installer.jar'), { force: true });
    await fs.promises.rm(path.join(dir, 'installer.jar.log'), { force: true });
    const args = this.loaderArgsFile(s);
    const legacy = meta.software === 'forge' ? `forge-${meta.build}.jar` : null;
    const hasLegacy = legacy && fs.existsSync(path.join(dir, legacy));
    if (!fs.existsSync(args.full) && !hasLegacy) throw new Error(`${provider.name} finished installing, but its server launch file is missing. Use "Download again" in Settings.`);
    // Older Forge releases launch a generated forge-*.jar instead of an argument file.
    if (meta.software === 'forge' && !fs.existsSync(args.full) && hasLegacy) {
      meta.jar = legacy;
      this.save(s);
    }
  }

  /** The command line that starts this server. */
  async commandLine(s) {
    const { meta, dir } = s;
    if (this.demo) {
      const java = this.java.forced || 'java';
      return { java, args: ['-jar', this.software.standin, meta.version || '1.21', this.software.get(meta.software).name] };
    }
    const feature = meta.java || javaFor(meta.version);
    const java = await this.java.ensure(feature, (done, total) => this.progress(s, `Downloading Java ${feature}`, done, total), this.downloadRetry(s));
    const fabricVanilla = await this.ensureFabricVanilla(s);
    const args = [`-Xms${Math.min(1024, meta.ram)}M`, `-Xmx${meta.ram}M`, '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8', '-Dterminal.jline=false', '-Dterminal.ansi=false'];
    if (fabricVanilla) {
      // Use the Windows proxy when one is configured, and tell newer Fabric launchers to use
      // the vanilla jar already placed in .fabric/server instead of asking Mojang again.
      args.push('-Djava.net.useSystemProxies=true', `-Dfabric.installer.server.gameJar=${fabricVanilla}`);
    }
    if (meta.software === 'neoforge' || meta.software === 'forge') {
      const provider = this.software.get(meta.software);
      const argsFile = this.loaderArgsFile(s);
      if (fs.existsSync(argsFile.full)) {
        args.push(`@${argsFile.file}`, 'nogui');
      } else if (meta.software === 'forge' && meta.jar && /^forge-.+\.jar$/i.test(meta.jar) && fs.existsSync(path.join(dir, meta.jar))) {
        // Forge before the argument-file format launched its generated forge-*.jar directly.
        args.push('-jar', meta.jar, 'nogui');
      } else {
        throw new Error(`The ${provider.name} server is not built yet. Use "Download again" in Settings.`);
      }
    } else {
      let jar = meta.jar || 'server.jar';
      if (!fs.existsSync(path.join(dir, jar))) {
        const found = fs.readdirSync(dir).filter((f) => f.toLowerCase().endsWith('.jar'));
        if (meta.software === 'custom' && found.length) jar = found[0];
        else if (meta.software === 'custom') throw new Error('There is no server .jar in this server\'s folder yet. Put yours there under Files (Upload), then start again.');
        else throw new Error('The server\'s file is missing. Use "Download again" in Settings.');
      }
      args.push('-jar', jar, 'nogui');
    }
    return { java, args };
  }

  async start(id) {
    const s = this.get(id);
    if (['starting', 'running', 'stopping', 'installing'].includes(s.state)) throw new Error('This server is already busy.');
    if (!s.meta.installed) throw new Error('This server was never set up completely. Use "Download again" in Settings.');
    const props = readProps(s.dir);
    const port = Number(props['server-port']) || s.meta.port;
    if (!(await portFree(port))) throw new Error(`Port ${port} is in use by another program (another server, perhaps). Stop that one, or change this server's port in Settings.`);
    s.wantStop = false;
    this.setState(s, 'starting');
    let cmd;
    try {
      if (s.meta.software === 'fabric' && this.addons) {
        this.progress(s, 'Checking Fabric API and Fabric Language Kotlin');
        await this.addons.ensureFabricDependencies(s);
      }
      cmd = await this.commandLine(s);
    } catch (e) {
      s.job = null;
      this.setState(s, 'crashed', e.message);
      throw e;
    }
    s.job = null;
    s.players.clear();
    this.line(s, `Starting ${s.meta.name} (${this.software.get(s.meta.software).name} ${s.meta.version}, ${s.meta.ram} MB)`, 'app');
    if (this.addons) await this.addons.announce(s).catch((e) => this.line(s, `DynaHost could not read the add-ons: ${e.message}`, 'err'));
    s.startLine = s.seq;
    const proc = spawn(cmd.java, cmd.args, { cwd: s.dir, windowsHide: true, stdio: ['pipe', 'pipe', 'pipe'] });
    s.proc = proc;
    s.startedAt = Date.now();
    const feed = (kind) => (chunk) => {
      const text = s.partial + chunk.toString('utf8');
      const parts = text.split(/\r?\n/);
      s.partial = parts.pop();
      for (const raw of parts) this.take(s, clean(raw), kind);
    };
    proc.stdout.on('data', feed('out'));
    proc.stderr.on('data', feed('err'));
    proc.stdin.on('error', () => {});
    proc.on('error', (e) => {
      if (s.proc !== proc) return;
      s.proc = null;
      this.line(s, `Java could not be started: ${e.message}`, 'err');
      this.setState(s, 'crashed', `Java could not be started (${e.message}).`);
    });
    proc.on('exit', (code) => this.ended(s, proc, code));
    this.changed(s);
    return this.view(s);
  }

  /** One line the server wrote. */
  take(s, text, kind) {
    if (!text) return;
    this.line(s, text, kind);
    const said = text.replace(/^(?:\[[^\]]*\] ?)+: /, '');
    if (said === text && !/^\[/.test(text)) return;
    if (s.state === 'starting' && /^Done \([\d.,]+ ?s\)!/.test(said)) {
      this.setState(s, 'running');
      if (this.addons) this.addons.confirm(s).catch(() => {});
      return;
    }
    let m;
    if ((m = /^(\S{1,32}) joined the game$/.exec(said))) {
      s.players.add(m[1]);
      this.changed(s);
    } else if ((m = /^(\S{1,32}) left the game$/.exec(said))) {
      s.players.delete(m[1]);
      this.changed(s);
    } else if ((m = /^There are (\d+) of a max(?: of)? (\d+) players online: ?(.*)$/.exec(said))) {
      s.players = new Set(m[3].split(',').map((x) => x.trim()).filter(Boolean));
      this.changed(s);
    }
  }

  ended(s, proc, code) {
    if (s.proc !== proc) return;
    if (s.partial) this.take(s, clean(s.partial), 'out');
    s.partial = '';
    s.proc = null;
    clearTimeout(s.killTimer);
    const wasRunning = s.state === 'running';
    s.loaded = null;
    s.players.clear();
    s.startedAt = 0;
    if (s.wantStop || (code === 0 && s.state !== 'starting')) {
      this.line(s, 'The server has stopped.', 'app');
      this.setState(s, 'stopped');
      if (s.afterStop) {
        const next = s.afterStop;
        s.afterStop = null;
        next();
      }
      return;
    }
    const problem = diagnose(s.lines, code);
    this.line(s, problem, 'err');
    const now = Date.now();
    s.crashes = s.crashes.filter((t) => now - t < 600000);
    s.crashes.push(now);
    this.setState(s, 'crashed', problem);
    // A server that was up and fell over is started again, but not for ever: three times in ten minutes.
    if (wasRunning && s.meta.autoRestart && s.crashes.length <= 3) {
      this.line(s, 'Starting it again in 5 seconds (switch this off in Settings).', 'app');
      s.restartTimer = setTimeout(() => {
        if (s.state === 'crashed') this.start(s.meta.id).catch(() => {});
      }, 5000);
    }
  }

  /** Types a command into the server's console. */
  command(id, text) {
    const s = this.get(id);
    const cmd = String(text || '').replace(/[\r\n]+/g, ' ').replace(/^\//, '').trim();
    if (!cmd) return;
    if (!s.proc || !['running', 'starting', 'stopping'].includes(s.state)) throw new Error('The server is not running: start it first.');
    this.line(s, `> ${cmd}`, 'in');
    s.proc.stdin.write(cmd + '\n');
  }

  /** Asks the server to save and stop; ends it by force when it has not gone after 45 seconds. */
  stop(id) {
    const s = this.get(id);
    clearTimeout(s.restartTimer);
    if (!s.proc) {
      if (s.state === 'crashed') this.setState(s, 'stopped');
      return Promise.resolve(this.view(s));
    }
    s.wantStop = true;
    if (s.state !== 'stopping') {
      this.setState(s, 'stopping');
      this.line(s, '> stop', 'in');
      try {
        s.proc.stdin.write('stop\n');
      } catch {
        // It is on its way out already.
      }
      s.killTimer = setTimeout(() => this.kill(id), 45000);
    }
    return new Promise((resolve) => {
      const proc = s.proc;
      proc.once('exit', () => setImmediate(() => resolve(this.view(s))));
    });
  }

  /** Ends the server at once. The last minutes of play may be lost. */
  kill(id) {
    const s = this.get(id);
    clearTimeout(s.restartTimer);
    if (!s.proc) return;
    s.wantStop = true;
    this.line(s, 'Ending the server by force.', 'app');
    s.proc.kill('SIGKILL');
  }

  async restart(id) {
    await this.stop(id);
    return this.start(id);
  }

  /** Stops every server: called before the app closes, so that no world is cut off mid-save. */
  async stopAll() {
    await Promise.all([...this.servers.values()].filter((s) => s.proc).map((s) => this.stop(s.meta.id)));
  }

  running() {
    return [...this.servers.values()].filter((s) => s.proc).length;
  }

  settings(id) {
    const s = this.get(id);
    const p = readProps(s.dir);
    return {
      name: s.meta.name,
      ram: s.meta.ram,
      maxRam: this.maxRam(),
      port: s.meta.port,
      autoRestart: !!s.meta.autoRestart,
      java: s.meta.java || 0,
      javaNeeded: javaFor(s.meta.version),
      motd: p.motd ?? 'A Minecraft Server',
      maxPlayers: Number(p['max-players'] ?? 20),
      gamemode: p.gamemode ?? 'survival',
      difficulty: p.difficulty ?? 'easy',
      pvp: (p.pvp ?? 'true') === 'true',
      onlineMode: (p['online-mode'] ?? 'true') === 'true',
      whitelist: (p['white-list'] ?? 'false') === 'true',
      viewDistance: Number(p['view-distance'] ?? 10),
      commandBlocks: (p['enable-command-block'] ?? 'false') === 'true',
      eula: /^\s*eula\s*=\s*true/m.test(fs.existsSync(path.join(s.dir, 'eula.txt')) ? fs.readFileSync(path.join(s.dir, 'eula.txt'), 'utf8') : ''),
    };
  }

  saveSettings(id, o) {
    const s = this.get(id);
    const { name, ram, port } = this.checkOptions({ name: o.name, software: s.meta.software, version: s.meta.version, ram: o.ram, port: o.port }, s);
    const oneOf = (v, list, fallback) => (list.includes(v) ? v : fallback);
    const between = (v, lo, hi, fallback) => (Number.isFinite(Number(v)) ? Math.max(lo, Math.min(hi, Math.round(Number(v)))) : fallback);
    s.meta.name = name;
    s.meta.ram = ram;
    s.meta.port = port;
    s.meta.autoRestart = !!o.autoRestart;
    s.meta.java = [8, 11, 17, 21, 25].includes(Number(o.java)) ? Number(o.java) : null;
    this.save(s);
    writeProps(s.dir, {
      'server-port': port,
      motd: String(o.motd ?? '').replace(/[\r\n]/g, ' ').slice(0, 120),
      'max-players': between(o.maxPlayers, 1, 500, 20),
      gamemode: oneOf(o.gamemode, ['survival', 'creative', 'adventure', 'spectator'], 'survival'),
      difficulty: oneOf(o.difficulty, ['peaceful', 'easy', 'normal', 'hard'], 'easy'),
      pvp: !!o.pvp,
      'online-mode': !!o.onlineMode,
      'white-list': !!o.whitelist,
      'view-distance': between(o.viewDistance, 2, 32, 10),
      'enable-command-block': !!o.commandBlocks,
    });
    if (o.eula === true) fs.writeFileSync(path.join(s.dir, 'eula.txt'), `# Accepted in DynaHost on ${new Date().toISOString()} (https://aka.ms/MinecraftEULA)\neula=true\n`);
    this.changed(s);
    return { ...this.settings(id), restartNeeded: !!s.proc };
  }

  /** Fetches the server's file again: mends a broken setup, and brings a newer build of the same version. */
  async reinstall(id) {
    const s = this.get(id);
    if (s.proc) throw new Error('Stop the server first.');
    if (s.state === 'installing') throw new Error('It is being set up already.');
    s.installing = this.install(s).catch(() => {});
    return this.view(s);
  }

  async remove(id) {
    const s = this.get(id);
    if (s.proc || s.state === 'installing') throw new Error('Stop the server before deleting it.');
    await fs.promises.rm(s.dir, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 });
    this.servers.delete(id);
    this.emit('event', { type: 'gone', id });
  }

  async duplicate(id) {
    const from = this.get(id);
    if (from.proc || from.state === 'installing') throw new Error('Stop the server before copying it.');
    const newId = `${id.replace(/-[0-9a-f]{6}$/, '')}-${crypto.randomBytes(3).toString('hex')}`;
    const dir = path.join(this.root, newId);
    await fs.promises.cp(from.dir, dir, { recursive: true, filter: (src) => path.basename(src) !== 'session.lock' });
    const meta = { ...from.meta, id: newId, name: `${from.meta.name} (copy)`.slice(0, 40), port: this.nextPort(), created: Date.now() };
    const s = this.fresh(meta, dir);
    this.servers.set(newId, s);
    this.save(s);
    writeProps(dir, { 'server-port': meta.port });
    this.changed(s);
    return this.view(s);
  }

  async usage(id) {
    const s = this.get(id);
    return { memory: s.proc ? await memoryOf(s.proc.pid) : 0, limit: s.meta.ram, since: s.startedAt, players: s.players.size };
  }
}

module.exports = { Manager, PRESETS, diagnose, portFree };
