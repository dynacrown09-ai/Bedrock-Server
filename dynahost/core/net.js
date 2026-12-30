'use strict';
// Fetching from the internet: lists of versions as JSON, and files with their progress and a check
// of their fingerprint. Everything here fails with a sentence a person can read.
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { Readable } = require('stream');
const { pipeline } = require('stream/promises');

const VERSION = require('../package.json').version;
// The services ask every program to say who it is.
const AGENT = `DynaHost/${VERSION} (https://github.com/dynacrown09-ai/Bedrock-Server)`;

function offline(e, url) {
  const host = (() => { try { return new URL(url).host; } catch { return url; } })();
  const why = e && (e.name === 'TimeoutError' || e.name === 'AbortError') ? 'it did not answer in time' : 'there is no connection to it';
  const err = new Error(`Could not reach ${host}: ${why}. Check the internet connection and try again.`);
  err.offline = true;
  return err;
}

async function request(url, timeoutMs) {
  let res;
  try {
    res = await fetch(url, { headers: { 'User-Agent': AGENT, Accept: 'application/json, */*' }, redirect: 'follow', signal: AbortSignal.timeout(timeoutMs) });
  } catch (e) {
    throw offline(e, url);
  }
  if (!res.ok) throw new Error(`${new URL(url).host} answered ${res.status} for ${new URL(url).pathname}`);
  return res;
}

async function getJson(url) {
  const res = await request(url, 30000);
  try {
    return await res.json();
  } catch (e) {
    throw new Error(`${new URL(url).host} sent something that is not a list: ${e.message}`);
  }
}

/**
 * Downloads a file. It is written beside its place first and moved there when it is whole and its
 * fingerprint is right, so a download that broke off never looks like a finished one.
 * check: { sha256 | sha1 | sha512: hex } (optional). onProgress(done, total) with total 0 when unknown.
 */
async function download(url, dest, { check, onProgress } = {}) {
  const res = await request(url, 60000);
  const total = Number(res.headers.get('content-length')) || 0;
  const part = dest + '.part';
  await fs.promises.mkdir(path.dirname(dest), { recursive: true });
  const kind = check && (check.sha256 ? 'sha256' : check.sha512 ? 'sha512' : check.sha1 ? 'sha1' : null);
  const hash = kind ? crypto.createHash(kind) : null;
  let done = 0;
  let last = 0;
  const body = Readable.fromWeb(res.body);
  body.on('data', (chunk) => {
    done += chunk.length;
    if (hash) hash.update(chunk);
    const now = Date.now();
    if (onProgress && now - last > 150) {
      last = now;
      onProgress(done, total);
    }
  });
  try {
    await pipeline(body, fs.createWriteStream(part));
  } catch (e) {
    await fs.promises.rm(part, { force: true });
    throw new Error(`The download of ${path.basename(dest)} broke off (${e.message}). Try again.`);
  }
  if (total && done !== total) {
    await fs.promises.rm(part, { force: true });
    throw new Error(`The download of ${path.basename(dest)} is incomplete (${done} of ${total} bytes). Try again.`);
  }
  if (hash) {
    const got = hash.digest('hex');
    if (got.toLowerCase() !== String(check[kind]).toLowerCase()) {
      await fs.promises.rm(part, { force: true });
      throw new Error(`The download of ${path.basename(dest)} does not match its fingerprint: it is damaged or not the real file. Try again.`);
    }
  }
  if (onProgress) onProgress(done, total || done);
  await fs.promises.rm(dest, { force: true });
  await fs.promises.rename(part, dest);
  return done;
}

/** This computer's address on the home network, for friends on the same Wi-Fi. */
function lanAddress() {
  const found = [];
  for (const [name, list] of Object.entries(os.networkInterfaces())) {
    for (const a of list || []) {
      // 169.254.x.x is what a computer gives itself when no network answers: nobody can reach it there.
      if (a.family !== 'IPv4' || a.internal || a.address.startsWith('169.254.')) continue;
      // Addresses that only this computer's own virtual machines can reach come last.
      const virtual = /vEthernet|VirtualBox|VMware|WSL|Hyper-V|docker|Loopback/i.test(name);
      found.push({ address: a.address, virtual });
    }
  }
  found.sort((a, b) => Number(a.virtual) - Number(b.virtual));
  return found.length ? found[0].address : null;
}

module.exports = { AGENT, VERSION, getJson, download, lanAddress };
