'use strict';
// Zip files, written and read piece by piece so that a large world never has to fit in memory.
const fs = require('fs');
const path = require('path');
const yazl = require('yazl');
const yauzl = require('yauzl');
const { pipeline } = require('stream/promises');

async function walk(dir, base, out) {
  let entries;
  try {
    entries = await fs.promises.readdir(dir, { withFileTypes: true });
  } catch {
    return;
  }
  if (!entries.length) out.push({ dir: true, rel: base });
  for (const e of entries) {
    const full = path.join(dir, e.name);
    const rel = base ? `${base}/${e.name}` : e.name;
    if (e.isDirectory()) await walk(full, rel, out);
    // The lock a running server holds on its world cannot be read on Windows, and is not needed.
    else if (e.isFile() && e.name !== 'session.lock') out.push({ full, rel });
  }
}

/** Zips folders. items: [{ from: absolute folder, as: its name in the zip }]. Returns the number of files. */
async function zipFolders(items, dest, onProgress) {
  const files = [];
  for (const item of items) await walk(item.from, item.as, files);
  const zip = new yazl.ZipFile();
  await fs.promises.mkdir(path.dirname(dest), { recursive: true });
  const part = dest + '.part';
  const written = pipeline(zip.outputStream, fs.createWriteStream(part));
  let n = 0;
  for (const f of files) {
    if (f.dir) {
      zip.addEmptyDirectory(f.rel);
      continue;
    }
    try {
      // Read whole and added as it was at that moment: a file the server changes meanwhile cannot break the zip.
      const data = await fs.promises.readFile(f.full);
      zip.addBuffer(data, f.rel);
      n++;
    } catch {
      // Gone, or held by the server: left out.
    }
    if (onProgress && n % 25 === 0) onProgress(n, files.length);
  }
  zip.end();
  await written;
  await fs.promises.rm(dest, { force: true });
  await fs.promises.rename(part, dest);
  return n;
}

function open(file) {
  return new Promise((resolve, reject) => {
    yauzl.open(file, { lazyEntries: true, autoClose: true }, (err, zip) => (err ? reject(new Error(`This is not a zip file that can be read (${err.message}).`)) : resolve(zip)));
  });
}

/** yauzl refuses names that point outside the folder, and broken zips; said in plain words. */
const unusable = (e) => new Error(`This zip cannot be used: it is damaged, or it names a file outside its own folder (${e.message}).`);

/** The names in a zip, folders ending in "/". */
async function listZip(file) {
  const zip = await open(file);
  return new Promise((resolve, reject) => {
    const names = [];
    zip.on('entry', (e) => {
      names.push(e.fileName);
      zip.readEntry();
    });
    zip.on('end', () => resolve(names));
    zip.on('error', (e) => reject(unusable(e)));
    zip.readEntry();
  });
}

/**
 * Unpacks a zip into a folder. place(name) gives the path inside the folder for an entry, or null to
 * skip it. Nothing is ever written outside the folder, whatever the names in the zip say.
 */
async function unzip(file, destDir, place = (name) => name, onProgress) {
  const zip = await open(file);
  const root = path.resolve(destDir);
  await fs.promises.mkdir(root, { recursive: true });
  let n = 0;
  return new Promise((resolve, reject) => {
    const fail = (e) => {
      if (!/^The zip|^This zip/.test(e.message)) e = unusable(e);
      try {
        zip.close();
      } catch {
        // Closed already.
      }
      reject(e);
    };
    zip.on('entry', (entry) => {
      const rel = place(entry.fileName);
      if (rel == null || rel === '') return zip.readEntry();
      const target = path.resolve(root, rel);
      if (target !== root && !target.startsWith(root + path.sep)) return fail(new Error(`The zip holds a file that wants to go outside its folder (${entry.fileName}). It was not unpacked.`));
      if (/\/$/.test(entry.fileName)) {
        fs.promises.mkdir(target, { recursive: true }).then(() => zip.readEntry(), fail);
        return;
      }
      zip.openReadStream(entry, (err, stream) => {
        if (err) return fail(err);
        fs.promises
          .mkdir(path.dirname(target), { recursive: true })
          .then(() => pipeline(stream, fs.createWriteStream(target)))
          .then(() => {
            n++;
            if (onProgress && n % 25 === 0) onProgress(n, zip.entryCount);
            zip.readEntry();
          }, fail);
      });
    });
    zip.on('end', () => resolve(n));
    zip.on('error', fail);
    zip.readEntry();
  });
}

module.exports = { zipFolders, unzip, listZip };
