'use strict';
// The server's folder: looking around in it, and reading and changing its text files.
// Nothing here ever reaches outside the folder of the server it was asked about.
const fs = require('fs');
const path = require('path');
const { pipeline } = require('stream/promises');

const TEXT_LIMIT = 1024 * 1024;
const TEXT = /\.(ya?ml|json5?|properties|txt|toml|cfg|conf|ini|log|md|mcmeta|mcfunction|sh|bat|cmd|xml|csv|lang|sk|js|html?|css|secret)$/i;

class Files {
  constructor(manager) {
    this.m = manager;
  }

  /** The real path of a path given from the screen; refuses anything that leads out of the server's folder. */
  at(id, rel) {
    const root = path.resolve(this.m.get(id).dir);
    const clean = String(rel || '').replace(/\\/g, '/').replace(/^\/+/, '');
    const full = path.resolve(root, clean);
    if (full !== root && !full.startsWith(root + path.sep)) throw new Error('That is outside the server\'s folder.');
    return { root, full, rel: path.relative(root, full).split(path.sep).join('/') };
  }

  async list(id, rel) {
    const { full, rel: here } = this.at(id, rel);
    let entries;
    try {
      entries = await fs.promises.readdir(full, { withFileTypes: true });
    } catch {
      throw new Error('This folder is not there any more.');
    }
    const items = [];
    for (const e of entries) {
      // DynaHost's own note about the server is not for editing by hand.
      if (here === '' && e.name === 'dynahost.json') continue;
      let st;
      try {
        st = await fs.promises.stat(path.join(full, e.name));
      } catch {
        continue;
      }
      items.push({ name: e.name, dir: st.isDirectory(), size: st.isDirectory() ? 0 : st.size, changed: st.mtimeMs, text: !st.isDirectory() && TEXT.test(e.name) });
    }
    items.sort((a, b) => Number(b.dir) - Number(a.dir) || a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }));
    return { path: here, items };
  }

  async read(id, rel) {
    const { full } = this.at(id, rel);
    const st = await fs.promises.stat(full).catch(() => null);
    if (!st || !st.isFile()) throw new Error('This file is not there any more.');
    if (st.size > TEXT_LIMIT) throw new Error('This file is too large to edit here (over 1 MB). Open the folder and use an editor of your own.');
    const data = await fs.promises.readFile(full);
    if (data.includes(0)) throw new Error('This is not a text file, so it cannot be edited here.');
    return { path: rel, text: data.toString('utf8') };
  }

  async write(id, rel, text) {
    const { full, root } = this.at(id, rel);
    if (full === root) throw new Error('Name a file.');
    await fs.promises.mkdir(path.dirname(full), { recursive: true });
    await fs.promises.writeFile(full, String(text));
    return { saved: true, restartNeeded: !!this.m.get(id).proc };
  }

  async mkdir(id, rel) {
    const { full } = this.at(id, rel);
    await fs.promises.mkdir(full, { recursive: true });
  }

  async remove(id, rel) {
    const { full, root, rel: clean } = this.at(id, rel);
    if (full === root) throw new Error('The server\'s folder itself is deleted with "Delete server".');
    if (clean === 'dynahost.json') throw new Error('DynaHost needs this file to know the server.');
    await fs.promises.rm(full, { recursive: true, force: true, maxRetries: 3, retryDelay: 150 });
  }

  async rename(id, rel, newName) {
    const { full, root } = this.at(id, rel);
    const name = String(newName || '').trim();
    if (!name || /[\\/:*?"<>|]/.test(name) || name === '.' || name === '..') throw new Error('That name cannot be used for a file.');
    if (full === root) throw new Error('Name a file.');
    const to = path.join(path.dirname(full), name);
    if (fs.existsSync(to)) throw new Error('There is already something with that name here.');
    await fs.promises.rename(full, to);
  }

  /** Takes a file sent from the screen into a folder of the server. */
  async upload(id, relDir, name, stream) {
    const safe = path.basename(String(name || '')).replace(/[\\/:*?"<>|]/g, '_');
    if (!safe || safe === '.' || safe === '..') throw new Error('The file has no usable name.');
    const { full } = this.at(id, `${relDir || ''}/${safe}`);
    await fs.promises.mkdir(path.dirname(full), { recursive: true });
    const part = full + '.part';
    try {
      await pipeline(stream, fs.createWriteStream(part));
    } catch (e) {
      await fs.promises.rm(part, { force: true });
      throw new Error(`The file did not arrive whole (${e.message}).`);
    }
    await fs.promises.rm(full, { force: true });
    await fs.promises.rename(part, full);
    return { name: safe };
  }
}

module.exports = { Files };
