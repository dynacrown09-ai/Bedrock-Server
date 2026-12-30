'use strict';
// The door between the screen and the servers: a small web server on this computer only.
// The window of the app (or a browser, for the preview) loads the screen from it and talks to it.
const fs = require('fs');
const os = require('os');
const http = require('http');
const path = require('path');
const crypto = require('crypto');
const { Manager, PRESETS } = require('./servers');
const { Addons } = require('./addons');
const { Files } = require('./files');
const { Players } = require('./players');
const { Backups } = require('./backups');
const { VERSION, lanAddress } = require('./net');

const UI = path.join(__dirname, '..', 'ui');
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png', '.svg': 'image/svg+xml' };

function readBody(req, limit = 4 * 1024 * 1024) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on('data', (c) => {
      size += c.length;
      if (size > limit) {
        reject(new Error('That is too much to send at once.'));
        req.destroy();
      } else chunks.push(c);
    });
    req.on('end', () => {
      if (!chunks.length) return resolve({});
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')));
      } catch {
        reject(new Error('The screen sent something that could not be read.'));
      }
    });
    req.on('error', reject);
  });
}

class App {
  /**
   * home: where servers, backups and downloads are kept. demo: the preview, which runs a stand-in
   * instead of real servers and asks no password. host, port: where to listen (port 0: any free one).
   */
  constructor({ home, demo = false, host = '127.0.0.1', port = 0, javaPath = null }) {
    this.demo = demo;
    this.host = host;
    this.wantPort = port;
    this.token = demo ? null : crypto.randomBytes(24).toString('hex');
    this.manager = new Manager({ home, demo, javaPath });
    this.addons = new Addons(this.manager);
    this.files = new Files(this.manager);
    this.players = new Players(this.manager);
    this.backups = new Backups(this.manager);
    this.streams = new Set();
    this.manager.on('event', (ev) => {
      const data = `data: ${JSON.stringify(ev)}\n\n`;
      for (const res of this.streams) res.write(data);
    });
    this.server = http.createServer((req, res) => this.handle(req, res));
  }

  listen() {
    return new Promise((resolve, reject) => {
      this.server.once('error', reject);
      this.server.listen(this.wantPort, this.host, () => {
        this.port = this.server.address().port;
        resolve(this.port);
      });
    });
  }

  /** The address the window opens. */
  url() {
    return `http://127.0.0.1:${this.port}/${this.token ? `?t=${this.token}` : ''}`;
  }

  async close() {
    await this.manager.stopAll();
    for (const res of this.streams) res.end();
    await new Promise((resolve) => this.server.close(resolve));
    this.server.closeAllConnections?.();
  }

  allowed(req, url) {
    if (!this.token) return true;
    // Only this computer, asked for by its own name: a web page elsewhere cannot borrow the address.
    const host = String(req.headers.host || '');
    if (host !== `127.0.0.1:${this.port}` && host !== `localhost:${this.port}`) return false;
    const origin = req.headers.origin;
    if (origin && origin !== `http://${host}`) return false;
    const cookie = /(?:^|;\s*)dh=([0-9a-f]+)/.exec(String(req.headers.cookie || ''));
    const given = (cookie && cookie[1]) || url.searchParams.get('t') || '';
    return given.length === this.token.length && crypto.timingSafeEqual(Buffer.from(given), Buffer.from(this.token));
  }

  send(res, code, body) {
    const data = JSON.stringify(body);
    res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
    res.end(data);
  }

  async handle(req, res) {
    const url = new URL(req.url, 'http://local');
    try {
      if (!this.allowed(req, url)) {
        res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('DynaHost only answers its own window.');
        return;
      }
      if (url.pathname.startsWith('/api/')) {
        const out = await this.api(req, res, url);
        if (out !== undefined) this.send(res, 200, out === null ? { ok: true } : out);
        return;
      }
      this.page(req, res, url);
    } catch (e) {
      if (res.headersSent) return res.end();
      const mine = !(e instanceof TypeError || e instanceof ReferenceError || e instanceof RangeError);
      if (!mine) console.error(e);
      this.send(res, mine ? 400 : 500, { error: mine ? e.message : `DynaHost made a mistake (${e.message}). Please report this.` });
    }
  }

  page(req, res, url) {
    let name = url.pathname === '/' ? '/index.html' : url.pathname;
    const file = name === '/icon.png' ? path.join(__dirname, '..', 'assets', 'icon.png') : path.join(UI, path.normalize(name).replace(/^([\\/]|\.\.)+/, ''));
    if (!file.startsWith(UI) && name !== '/icon.png') name = null;
    if (!name || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
      res.writeHead(404, { 'Content-Type': 'text/plain' });
      return res.end('Not here.');
    }
    const headers = { 'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-store' };
    if (this.token && url.searchParams.get('t')) headers['Set-Cookie'] = `dh=${this.token}; HttpOnly; SameSite=Strict; Path=/`;
    res.writeHead(200, headers);
    fs.createReadStream(file).pipe(res);
  }

  stream(res, file, name) {
    const st = fs.statSync(file);
    res.writeHead(200, { 'Content-Type': 'application/octet-stream', 'Content-Length': st.size, 'Content-Disposition': `attachment; filename="${encodeURIComponent(name)}"` });
    fs.createReadStream(file).pipe(res);
  }

  async api(req, res, url) {
    const m = this.manager;
    const method = req.method;
    const parts = url.pathname.slice(5).split('/').map(decodeURIComponent);
    const q = (k) => url.searchParams.get(k) || '';

    if (parts[0] === 'state' && method === 'GET') {
      return {
        version: VERSION,
        demo: this.demo,
        servers: m.list(),
        software: m.software.list(),
        presets: PRESETS.map((p) => ({ id: p.id, name: p.name, about: p.about, island: !!p.island })),
        maxRam: m.maxRam(),
        totalRam: Math.round(os.totalmem() / 1048576),
        nextPort: m.nextPort(),
        lan: lanAddress(),
        home: m.home,
      };
    }
    if (parts[0] === 'events' && method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-store', Connection: 'keep-alive', 'X-Accel-Buffering': 'no' });
      res.write(': connected\n\n');
      this.streams.add(res);
      const beat = setInterval(() => res.write(': still here\n\n'), 20000);
      req.on('close', () => {
        clearInterval(beat);
        this.streams.delete(res);
      });
      return undefined;
    }
    if (parts[0] === 'versions' && method === 'GET') return m.software.versions(q('software'));
    if (parts[0] === 'packs' && parts[1] === 'search' && method === 'GET') return this.addons.search(null, q('q'), 'packs');
    if (parts[0] === 'modpack' && method === 'POST') {
      const body = await readBody(req);
      const plan = await this.addons.packPlan(String(body.project || ''));
      return m.create({ name: body.name || plan.title, software: plan.software, version: plan.version, ram: body.ram, port: body.port, eula: body.eula, modpack: plan });
    }
    if (parts[0] !== 'servers') throw new Error('DynaHost does not know that request.');
    if (parts.length === 1 && method === 'POST') return m.create(await readBody(req));

    const id = parts[1];
    const what = parts[2] || '';
    const sub = parts[3] || '';
    m.get(id);
    if (!what && method === 'DELETE') {
      await m.remove(id);
      if (url.searchParams.get('backups') === '1') await fs.promises.rm(this.backups.dirOf(id), { recursive: true, force: true });
      return null;
    }
    if (!what && method === 'GET') return m.view(m.get(id));

    if (method === 'GET') {
      switch (what) {
        case 'console': {
          const after = Number(q('after')) || 0;
          return { lines: m.get(id).lines.filter((l) => l.n > after) };
        }
        case 'settings':
          return m.settings(id);
        case 'usage':
          return m.usage(id);
        case 'players':
          return this.players.view(id);
        case 'files':
          return this.files.list(id, q('path'));
        case 'file':
          return this.files.read(id, q('path'));
        case 'download': {
          const { full } = this.files.at(id, q('path'));
          if (!fs.existsSync(full) || !fs.statSync(full).isFile()) throw new Error('This file is not there any more.');
          this.stream(res, full, path.basename(full));
          return undefined;
        }
        case 'addons':
          if (sub === 'search') return this.addons.search(id, q('q'));
          return this.addons.list(id);
        case 'backups':
          if (sub === 'download') {
            this.stream(res, this.backups.fileOf(id, q('name')), q('name'));
            return undefined;
          }
          return { items: this.backups.list(id), worlds: this.backups.worlds(m.get(id)), folder: this.backups.dirOf(id) };
        default:
          throw new Error('DynaHost does not know that request.');
      }
    }

    // A file sent as it is: into the server's folder, or a world to bring in.
    if (method === 'POST' && what === 'upload') return this.files.upload(id, q('path'), q('name'), req);
    if (method === 'POST' && what === 'world') {
      const tmp = path.join(os.tmpdir(), `dynahost-world-${crypto.randomBytes(6).toString('hex')}.zip`);
      try {
        await require('stream/promises').pipeline(req, fs.createWriteStream(tmp));
        return await this.backups.importWorld(id, tmp);
      } finally {
        await fs.promises.rm(tmp, { force: true });
      }
    }

    const body = await readBody(req);
    if (method === 'PUT' && what === 'settings') return m.saveSettings(id, body);
    if (method === 'PUT' && what === 'file') return this.files.write(id, body.path, body.text);
    if (method !== 'POST') throw new Error('DynaHost does not know that request.');
    switch (what) {
      case 'start':
        return m.start(id);
      case 'stop':
        // Answers at once; the screen hears the rest from the events.
        m.stop(id).catch(() => {});
        return m.view(m.get(id));
      case 'kill':
        m.kill(id);
        return null;
      case 'restart':
        m.restart(id).catch((e) => m.line(m.get(id), e.message, 'err'));
        return null;
      case 'command':
        m.command(id, body.text);
        return null;
      case 'duplicate':
        return m.duplicate(id);
      case 'reinstall':
        return m.reinstall(id);
      case 'bedrock':
        return this.addons.bedrock(id, !!body.on);
      case 'players':
        this.players.act(id, body.action, body.name, body.reason);
        return null;
      case 'files':
        if (sub === 'mkdir') await this.files.mkdir(id, body.path);
        else if (sub === 'delete') await this.files.remove(id, body.path);
        else if (sub === 'rename') await this.files.rename(id, body.path, body.name);
        else throw new Error('DynaHost does not know that request.');
        return null;
      case 'addons':
        if (sub === 'install') return this.addons.install(id, String(body.project || ''), body.title);
        if (sub === 'toggle') return this.addons.toggle(id, body.file, !!body.enabled);
        if (sub === 'remove') return this.addons.remove(id, body.file);
        if (sub === 'update') return this.addons.updateAll(id);
        throw new Error('DynaHost does not know that request.');
      case 'backups':
        if (!sub) return this.backups.create(id, body.label);
        if (sub === 'restore') return this.backups.restore(id, body.name);
        if (sub === 'delete') {
          this.backups.remove(id, body.name);
          return null;
        }
        throw new Error('DynaHost does not know that request.');
      default:
        throw new Error('DynaHost does not know that request.');
    }
  }
}

module.exports = { App };
