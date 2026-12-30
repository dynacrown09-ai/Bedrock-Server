'use strict';
// Fetching from the internet: lists of versions as JSON, and files with their progress and a check
// of their fingerprint. Everything here fails with a sentence a person can read.
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { Readable, Transform } = require('stream');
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

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** The fingerprint of a file already on disk, for checking a download that carried on from a part. */
async function hashFile(file, kind) {
  const hash = crypto.createHash(kind);
  await pipeline(fs.createReadStream(file), hash);
  return hash.digest('hex');
}

/**
 * Downloads a file. It is written beside its place first and moved there when it is whole and its
 * fingerprint is right, so a download that broke off never looks like a finished one.
 * check: { sha256 | sha1 | sha512: hex } (optional). onProgress(done, total) with total 0 when unknown.
 *
 * A slow connection is not a broken one: there is no limit on how long the whole download may
 * take, only on how long it may go quiet (stallMs with nothing arriving, connectMs waiting for
 * the service to answer at all). Java is tens of megabytes, and on a slow line it takes minutes
 * of steady trickling — that works now, where a single 60-second deadline used to abort it.
 * When a download does break off, the part already fetched is kept and the next try asks the
 * service for the rest of the file (an HTTP Range), instead of starting again from zero; the
 * kept part is matched to this download by a small note of its address, length and fingerprint
 * from the service, and thrown away when it does not match. onRetry(message) is called, when
 * given, before each fresh try, so the caller can say what happened in its console.
 */
async function download(url, dest, { check, onProgress, onRetry, connectMs = 30000, stallMs = 30000, retries = 5, retryDelayMs = 1000 } = {}) {
  const name = path.basename(dest);
  const part = dest + '.part';
  const metaFile = part + '.json';
  const kind = check && (check.sha256 ? 'sha256' : check.sha512 ? 'sha512' : check.sha1 ? 'sha1' : null);
  const hostOf = () => { try { return new URL(url).host; } catch { return url; } };
  await fs.promises.mkdir(path.dirname(dest), { recursive: true });

  const readMeta = async () => {
    try {
      return JSON.parse(await fs.promises.readFile(metaFile, 'utf8'));
    } catch {
      return null;
    }
  };
  const writeMeta = async (meta) => {
    try {
      await fs.promises.writeFile(metaFile, JSON.stringify(meta));
    } catch {
      // The note is only there to make carrying on safe; without it the part is simply not trusted.
    }
  };
  const discard = async () => {
    await fs.promises.rm(part, { force: true });
    await fs.promises.rm(metaFile, { force: true });
  };
  const hasPart = async () => {
    try {
      return (await fs.promises.stat(part)).size > 0;
    } catch {
      return false;
    }
  };

  const tries = Math.max(0, retries) + 1;
  for (let attempt = 0; attempt < tries; attempt++) {
    // Saying the failure plainly, once the tries run out. A kept part can be carried on from.
    const giveUp = (err, resumable) => {
      err.message += resumable ? ' Try again: DynaHost will carry on where it stopped.' : ' Try again.';
      throw err;
    };
    const retry = async (err) => {
      if (attempt >= tries - 1) return false;
      if (onRetry) {
        try {
          onRetry(err.message);
        } catch {
          // A note in the console must never stop the download itself.
        }
      }
      await sleep(Math.min(retryDelayMs * 2 ** attempt, 15000));
      return true;
    };

    // What is already on disk from an earlier try, and may be carried on from.
    const meta = await readMeta();
    let offset = 0;
    try {
      const st = await fs.promises.stat(part);
      if (st.size > 0 && meta && meta.url === url && !(meta.total > 0 && st.size > meta.total)) offset = st.size;
      else if (st.size > 0) await discard();
    } catch {
      // Nothing fetched yet.
    }

    const controller = new AbortController();
    let connectHit = false;
    let stallHit = false;
    const connectTimer = setTimeout(() => {
      connectHit = true;
      controller.abort();
    }, connectMs);
    const headers = { 'User-Agent': AGENT, Accept: '*/*' };
    if (offset > 0) headers.Range = `bytes=${offset}-`;

    let res;
    try {
      res = await fetch(url, { headers, redirect: 'follow', signal: controller.signal });
    } catch (e) {
      clearTimeout(connectTimer);
      const err = new Error(`Could not reach ${hostOf()}: ${connectHit ? 'it did not answer in time' : 'there is no connection to it'}. Check the internet connection.`);
      err.offline = true;
      if (await retry(err)) continue;
      giveUp(err, offset > 0);
    }
    clearTimeout(connectTimer);
    const cancelBody = async () => {
      try {
        await res.body?.cancel();
      } catch {
        // It is already gone.
      }
    };

    let total = 0;
    let append = false;
    let done = offset;
    let whole = false;

    if (res.status === 416 && offset > 0) {
      // Asked to carry on from the end of the file: the part is already the whole file.
      await cancelBody();
      const m = /\*\/(\d+)/.exec(res.headers.get('content-range') || '');
      const all = m ? Number(m[1]) : 0;
      if (all && offset === all) {
        total = all;
        whole = true;
      } else {
        await discard();
        const err = new Error(`The download of ${name} could not carry on where it stopped`);
        if (await retry(err)) continue;
        giveUp(err, false);
      }
    } else if (res.status === 206) {
      const m = /^bytes (\d+)-(\d+)\/(\d+|\*)$/.exec((res.headers.get('content-range') || '').trim());
      const start = m ? Number(m[1]) : NaN;
      const rangeTotal = m && m[3] !== '*' ? Number(m[3]) : 0;
      const etag = res.headers.get('etag');
      if (offset === 0 && start === 0) {
        // A part-answer to a whole-file ask is still the whole file, from the start.
        total = rangeTotal || Number(res.headers.get('content-length')) || 0;
        done = 0;
      } else if (start !== offset || (meta && meta.etag && etag && meta.etag !== etag)) {
        // The service sent a different file, or a different place in it, than the part belongs to.
        await cancelBody();
        await discard();
        const err = new Error(`The download of ${name} could not carry on where it stopped`);
        if (await retry(err)) continue;
        giveUp(err, false);
      } else {
        append = true;
        total = rangeTotal || offset + (Number(res.headers.get('content-length')) || 0);
      }
    } else if (res.ok) {
      // The whole file, again: no Range was asked for, or the service ignored it and sent all of it.
      append = false;
      done = 0;
      total = Number(res.headers.get('content-length')) || 0;
    } else {
      await cancelBody();
      const retryable = res.status === 408 || res.status === 429 || res.status >= 500;
      let pathname = '';
      try {
        pathname = new URL(url).pathname;
      } catch {
        // The host alone will have to do.
      }
      const err = new Error(`${hostOf()} answered ${res.status} for ${pathname}`);
      if (!retryable) {
        await discard();
        giveUp(err, false);
      }
      if (await retry(err)) continue;
      giveUp(err, offset > 0);
    }

    if (!whole) {
      if (!res.body) {
        const err = new Error(`The download of ${name} broke off (the service sent nothing)`);
        if (await retry(err)) continue;
        giveUp(err, append && (await hasPart()));
      }
      // Remember what this file is, before the bytes start, so a part fetched now can be
      // trusted to belong to it when the next try carries on.
      await writeMeta({ url, total: total || null, etag: res.headers.get('etag'), lastModified: res.headers.get('last-modified') });
      if (onProgress && append) onProgress(done, total);

      let stallTimer;
      const arm = () => {
        clearTimeout(stallTimer);
        stallTimer = setTimeout(() => {
          stallHit = true;
          controller.abort();
        }, stallMs);
      };
      arm();
      let last = 0;
      const tap = new Transform({
        transform(chunk, _enc, cb) {
          done += chunk.length;
          arm();
          const now = Date.now();
          if (onProgress && now - last > 150) {
            last = now;
            onProgress(done, total);
          }
          cb(null, chunk);
        },
      });
      try {
        await pipeline(Readable.fromWeb(res.body), tap, fs.createWriteStream(part, { flags: append ? 'a' : 'w' }));
      } catch (e) {
        clearTimeout(stallTimer);
        const err = stallHit
          ? new Error(`The download of ${name} stalled (no data for ${Math.round(stallMs / 1000)} seconds)`)
          : new Error(`The download of ${name} broke off (${e.message || 'the connection was lost'})`);
        if (total && done > total) await discard();
        if (await retry(err)) continue;
        giveUp(err, await hasPart());
      }
      clearTimeout(stallTimer);

      if (total && done !== total) {
        const err = new Error(`The download of ${name} is incomplete (${done} of ${total} bytes)`);
        if (done > total) await discard();
        if (await retry(err)) continue;
        giveUp(err, done < total && (await hasPart()));
      }
    }

    if (kind) {
      const got = await hashFile(part, kind);
      if (got.toLowerCase() !== String(check[kind]).toLowerCase()) {
        // Damaged in transit, or carried on from a part of a different file: throw it away whole.
        await discard();
        const err = new Error(`The download of ${name} does not match its fingerprint: it is damaged or not the real file`);
        if (await retry(err)) continue;
        giveUp(err, false);
      }
    }
    if (onProgress) onProgress(done, total || done);
    await fs.promises.rm(dest, { force: true });
    await fs.promises.rename(part, dest);
    await fs.promises.rm(metaFile, { force: true });
    return done;
  }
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
