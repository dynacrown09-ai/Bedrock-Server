'use strict';
// Backups of the worlds, putting one back, and taking in a world from a zip file.
const fs = require('fs');
const path = require('path');
const { zipFolders, unzip, listZip } = require('./zip');
const { readProps } = require('./props');

const SAFE = /^[A-Za-z0-9 ._()-]{1,80}\.zip$/;

class Backups {
  constructor(manager) {
    this.m = manager;
  }

  dirOf(id) {
    return path.join(this.m.backupRoot, id);
  }

  /** The folders of the server that are worlds: every folder directly in it that holds a level.dat. */
  worlds(s) {
    const out = [];
    for (const e of fs.readdirSync(s.dir, { withFileTypes: true })) {
      if (e.isDirectory() && fs.existsSync(path.join(s.dir, e.name, 'level.dat'))) out.push(e.name);
    }
    return out.sort();
  }

  list(id) {
    this.m.get(id);
    let names = [];
    try {
      names = fs.readdirSync(this.dirOf(id));
    } catch {
      names = [];
    }
    return names
      .filter((n) => n.endsWith('.zip'))
      .map((n) => {
        const st = fs.statSync(path.join(this.dirOf(id), n));
        return { name: n, size: st.size, made: st.mtimeMs };
      })
      .sort((a, b) => b.made - a.made);
  }

  fileOf(id, name) {
    if (!SAFE.test(String(name))) throw new Error('There is no backup of that name.');
    const file = path.join(this.dirOf(id), name);
    if (!fs.existsSync(file)) throw new Error('This backup is not there any more.');
    return file;
  }

  /** Waits for a line of the console that fits, at most so many milliseconds. */
  waitFor(s, pattern, ms) {
    return new Promise((resolve) => {
      const done = (ok) => {
        clearTimeout(timer);
        this.m.off('event', on);
        resolve(ok);
      };
      const on = (ev) => {
        if (ev.type === 'line' && ev.id === s.meta.id && pattern.test(ev.line.text)) done(true);
      };
      const timer = setTimeout(() => done(false), ms);
      this.m.on('event', on);
    });
  }

  /** Zips the worlds. While the server runs, it is told to write everything down first and to hold still. */
  async create(id, label) {
    const s = this.m.get(id);
    if (s.backingUp) throw new Error('A backup is being made already.');
    const worlds = this.worlds(s);
    if (!worlds.length) throw new Error('This server has no world yet. Start it once, then back it up.');
    s.backingUp = true;
    const live = s.state === 'running';
    try {
      if (live) {
        this.m.command(id, 'save-off');
        const saved = this.waitFor(s, /Saved the game|Saved the world/i, 60000);
        this.m.command(id, 'save-all flush');
        await saved;
      }
      const stamp = new Date().toISOString().replace(/[:T]/g, '-').slice(0, 19);
      const tag = String(label || '').replace(/[^A-Za-z0-9 _()-]/g, '').trim().slice(0, 30);
      const name = `${stamp}${tag ? ' ' + tag : ''}.zip`;
      const dest = path.join(this.dirOf(id), name);
      this.m.progress(s, 'Making a backup');
      const files = await zipFolders(worlds.map((w) => ({ from: path.join(s.dir, w), as: w })), dest, (n, total) => this.m.progress(s, 'Making a backup', n, total));
      const st = fs.statSync(dest);
      return { name, size: st.size, made: st.mtimeMs, files, worlds };
    } finally {
      s.backingUp = false;
      this.m.progress(s, null);
      if (live && s.proc) {
        try {
          this.m.command(id, 'save-on');
        } catch {
          // It stopped meanwhile.
        }
      }
    }
  }

  /** Puts a backup back: the worlds in it take the place of the ones there now. */
  async restore(id, name) {
    const s = this.m.get(id);
    const file = this.fileOf(id, name);
    if (s.proc || s.state === 'installing') throw new Error('Stop the server before putting a backup back.');
    const names = await listZip(file);
    const worlds = [...new Set(names.map((n) => n.split('/')[0]).filter(Boolean))];
    if (!worlds.some((w) => names.includes(`${w}/level.dat`))) throw new Error('This zip holds no world.');
    for (const w of worlds) {
      if (/[\\:]|^\.\.?$/.test(w)) throw new Error('This backup has folder names that cannot be used.');
      await fs.promises.rm(path.join(s.dir, w), { recursive: true, force: true, maxRetries: 3, retryDelay: 150 });
    }
    this.m.progress(s, 'Putting the backup back');
    try {
      const files = await unzip(file, s.dir, (n) => n, (n, total) => this.m.progress(s, 'Putting the backup back', n, total));
      return { files, worlds };
    } finally {
      this.m.progress(s, null);
    }
  }

  remove(id, name) {
    fs.rmSync(this.fileOf(id, name), { force: true });
  }

  /**
   * Makes a world from a zip the main world of the server. The zip may hold the world's folder or
   * its contents directly; the world is wherever its level.dat is. The world that was there is
   * backed up first.
   */
  async importWorld(id, zipFile) {
    const s = this.m.get(id);
    if (s.proc || s.state === 'installing') throw new Error('Stop the server before bringing in a world.');
    const names = await listZip(zipFile);
    const levels = names.filter((n) => /(^|\/)level\.dat$/.test(n)).sort((a, b) => a.split('/').length - b.split('/').length);
    if (!levels.length) throw new Error('There is no Minecraft world in this zip (no level.dat). A Bedrock world (.mcworld) cannot be used on this kind of server.');
    const prefix = levels[0].slice(0, levels[0].length - 'level.dat'.length);
    if (names.some((n) => n.startsWith(prefix + 'db/')) && !names.some((n) => n.startsWith(prefix + 'region/'))) throw new Error('This is a Bedrock world. A Java server cannot open it.');
    const level = readProps(s.dir)['level-name'] || 'world';
    if (/[\\/:]|^\.\.?$/.test(level)) throw new Error('The world\'s name in server.properties cannot be used as a folder.');
    let kept = null;
    if (this.worlds(s).length) kept = (await this.create(id, 'before import')).name;
    for (const w of [level, `${level}_nether`, `${level}_the_end`]) await fs.promises.rm(path.join(s.dir, w), { recursive: true, force: true, maxRetries: 3, retryDelay: 150 });
    this.m.progress(s, 'Unpacking the world');
    try {
      const files = await unzip(zipFile, path.join(s.dir, level), (n) => (n.startsWith(prefix) && n.length > prefix.length ? n.slice(prefix.length) : null), (n, total) => this.m.progress(s, 'Unpacking the world', n, total));
      await fs.promises.rm(path.join(s.dir, level, 'session.lock'), { force: true });
      return { files, world: level, kept };
    } finally {
      this.m.progress(s, null);
    }
  }
}

module.exports = { Backups };
