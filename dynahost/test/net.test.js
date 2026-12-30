'use strict';
// The downloader (core/net.js) against a local stand-in service that behaves badly on purpose:
// slow trickles, connections that break off halfway, stalls, and answers that ignore a Range ask.
// This is the Java download that used to fail with "aborted due to timeout": there was one
// 60-second deadline for the whole file, so a steadily-progressing download of tens of megabytes
// on a slow line could never finish, and the part already fetched was thrown away each time.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const http = require('http');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { download } = require('../core/net');

const bytes = (len, seed = 0) => {
  const b = Buffer.alloc(len);
  for (let i = 0; i < len; i++) b[i] = (i * 31 + seed * 17 + (i >> 3)) & 0xff;
  return b;
};
const sha256 = (buf) => crypto.createHash('sha256').update(buf).digest('hex');
const FAST = { connectMs: 5000, stallMs: 5000, retries: 3, retryDelayMs: 5 };

async function withServer(handler, fn) {
  const requests = [];
  const sockets = new Set();
  const server = http.createServer((req, res) => {
    req.on('error', () => {});
    res.on('error', () => {});
    const rec = { url: req.url, range: req.headers.range || null };
    requests.push(rec);
    handler(req, res, rec, requests.length);
  });
  server.on('connection', (s) => {
    sockets.add(s);
    s.on('close', () => sockets.delete(s));
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const base = `http://127.0.0.1:${server.address().port}/file.bin`;
  try {
    return await fn(base, requests);
  } finally {
    for (const s of sockets) s.destroy();
    await new Promise((r) => server.close(r));
  }
}

async function inTmp(fn) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'dynahost-net-'));
  try {
    return await fn(path.join(dir, 'java-25.zip'));
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

/** The slice from `start` to the end, as a 200 (start 0) or a 206 part, and finished. */
function sendFrom(res, buf, start = 0) {
  res.writeHead(start > 0 ? 206 : 200, {
    'Content-Length': buf.length - start,
    ...(start > 0 ? { 'Content-Range': `bytes ${start}-${buf.length - 1}/${buf.length}` } : {}),
  });
  res.end(buf.subarray(start));
}

const rangeStart = (rec) => {
  const m = rec && /^bytes=(\d+)-$/.exec(rec.range || '');
  return m ? Number(m[1]) : null;
};

test('a slow download that keeps making progress is not aborted', async () => {
  const buf = bytes(8192);
  await inTmp(async (dest) => {
    await withServer((req, res) => {
      res.writeHead(200, { 'Content-Length': buf.length });
      let i = 0;
      const timer = setInterval(() => {
        if (i >= 8) {
          clearInterval(timer);
          res.end();
        } else {
          res.write(buf.subarray(i * 1024, (i + 1) * 1024));
          i++;
        }
      }, 120);
      res.on('close', () => clearInterval(timer));
    }, async (base) => {
      // Eight drips of 120ms: the whole download takes far longer than one stall window, yet no
      // gap between bytes ever reaches it, so it must be allowed to finish.
      const seen = [];
      const done = await download(base, dest, { ...FAST, retries: 0, stallMs: 250, onProgress: (d, t) => seen.push([d, t]) });
      assert.equal(done, buf.length);
      assert.deepEqual(fs.readFileSync(dest), buf);
      assert.deepEqual(seen[seen.length - 1], [buf.length, buf.length]);
      assert.ok(!fs.existsSync(dest + '.part'));
    });
  });
});

test('a download that breaks off carries on from where it stopped', async () => {
  const buf = bytes(30000, 1);
  await inTmp(async (dest) => {
    await withServer((req, res, rec, n) => {
      if (n === 1) {
        res.writeHead(200, { 'Content-Length': buf.length });
        res.write(buf.subarray(0, 10000));
        setTimeout(() => req.socket.destroy(), 30);
      } else {
        sendFrom(res, buf, rangeStart(rec) || 0);
      }
    }, async (base, requests) => {
      const notes = [];
      await download(base, dest, { ...FAST, onRetry: (m) => notes.push(m) });
      assert.deepEqual(fs.readFileSync(dest), buf);
      assert.equal(requests.length, 2);
      assert.ok(rangeStart(requests[1]) > 0, `the second try asked to carry on: ${requests[1].range}`);
      assert.match(notes.join('\n'), /broke off|incomplete/);
      assert.ok(!fs.existsSync(dest + '.part'));
      assert.ok(!fs.existsSync(dest + '.part.json'));
    });
  });
});

test('a service that ignores the Range ask sends the whole file again, cleanly', async () => {
  const buf = bytes(20000, 2);
  await inTmp(async (dest) => {
    await withServer((req, res, rec, n) => {
      if (n === 1) {
        res.writeHead(200, { 'Content-Length': buf.length });
        res.write(buf.subarray(0, 5000));
        setTimeout(() => req.socket.destroy(), 30);
      } else {
        sendFrom(res, buf, 0);
      }
    }, async (base, requests) => {
      await download(base, dest, FAST);
      assert.deepEqual(fs.readFileSync(dest), buf);
      assert.equal(requests.length, 2);
      assert.ok(rangeStart(requests[1]) > 0, 'Range was asked for');
    });
  });
});

test('the part already fetched is kept for the next try, even in a new download', async () => {
  const buf = bytes(24000, 3);
  let phase = 1;
  await inTmp(async (dest) => {
    const etag = '"java-25-test"';
    await withServer((req, res, rec) => {
      if (phase === 1) {
        res.writeHead(200, { 'Content-Length': buf.length, ETag: etag });
        res.write(buf.subarray(0, 4000));
        setTimeout(() => req.socket.destroy(), 30);
      } else {
        const start = rangeStart(rec) || 0;
        res.writeHead(start > 0 ? 206 : 200, {
          'Content-Length': buf.length - start,
          ETag: etag,
          ...(start > 0 ? { 'Content-Range': `bytes ${start}-${buf.length - 1}/${buf.length}` } : {}),
        });
        res.end(buf.subarray(start));
      }
    }, async (base, requests) => {
      await assert.rejects(download(base, dest, { ...FAST, retries: 0 }), /broke off|incomplete/);
      assert.ok(!fs.existsSync(dest));
      const kept = fs.statSync(dest + '.part').size;
      assert.ok(kept > 0, 'the fetched part is kept, not thrown away');

      phase = 2;
      await download(base, dest, { ...FAST, retries: 0 });
      assert.deepEqual(fs.readFileSync(dest), buf);
      assert.equal(rangeStart(requests[requests.length - 1]), kept, 'the new download carried on at the kept part');
    });
  });
});

test('a download that stalls gives up readably, and keeps its part', async () => {
  const buf = bytes(20000, 4);
  await inTmp(async (dest) => {
    await withServer((req, res) => {
      res.writeHead(200, { 'Content-Length': buf.length });
      res.write(buf.subarray(0, 2000));
      // Nothing more, ever: the line has gone quiet.
    }, async (base, requests) => {
      const started = Date.now();
      await assert.rejects(
        download(base, dest, { connectMs: 5000, stallMs: 200, retries: 1, retryDelayMs: 5 }),
        (e) => {
          assert.match(e.message, /stalled/);
          assert.match(e.message, /carry on where it stopped/);
          return true;
        },
      );
      assert.ok(Date.now() - started < 5000, 'the stall is noticed promptly, not after a whole-file deadline');
      assert.equal(requests.length, 2);
      assert.ok(!fs.existsSync(dest));
      assert.ok(fs.statSync(dest + '.part').size > 0, 'the part is kept for a later try');
    });
  });
});

test('bytes that do not match their fingerprint are thrown away and never kept', async () => {
  const good = bytes(12000, 5);
  const corrupt = bytes(12000, 9);
  await inTmp(async (dest) => {
    await withServer((req, res, rec) => sendFrom(res, corrupt, rangeStart(rec) || 0), async (base, requests) => {
      await assert.rejects(
        download(base, dest, { ...FAST, retries: 2, check: { sha256: sha256(good) } }),
        /fingerprint/,
      );
      assert.equal(requests.length, 3, 'each try fetched afresh');
      assert.ok(requests.every((r) => !r.range));
      assert.ok(!fs.existsSync(dest));
      assert.ok(!fs.existsSync(dest + '.part'), 'a damaged part is not carried on from');
    });
  });
});

test('a bad part carried on from is caught by the fingerprint and fetched afresh', async () => {
  const good = bytes(18000, 7);
  const other = bytes(18000, 8);
  await inTmp(async (dest) => {
    await withServer((req, res, rec, n) => {
      if (n === 1) {
        // The first bytes of a different file altogether, then the connection breaks.
        res.writeHead(200, { 'Content-Length': other.length });
        res.write(other.subarray(0, 6000));
        setTimeout(() => req.socket.destroy(), 30);
      } else if (n === 2) {
        sendFrom(res, good, rangeStart(rec) || 0);
      } else {
        sendFrom(res, good, 0);
      }
    }, async (base, requests) => {
      await download(base, dest, { ...FAST, check: { sha256: sha256(good) } });
      assert.deepEqual(fs.readFileSync(dest), good);
      assert.equal(requests.length, 3);
      assert.ok(!requests[2].range, 'the third try starts from the beginning');
    });
  });
});

test('a part that turns out to be the whole file is finished without fetching it again', async () => {
  const buf = bytes(9000, 11);
  let phase = 1;
  await inTmp(async (dest) => {
    await withServer((req, res) => {
      if (phase === 1) {
        // Every byte is sent, but the length promised is longer and the line then breaks:
        // the part on disk is whole, without DynaHost knowing it yet.
        res.writeHead(200, { 'Content-Length': buf.length + 100 });
        res.write(buf);
        setTimeout(() => req.socket.destroy(), 30);
      } else {
        res.writeHead(416, { 'Content-Range': `bytes */${buf.length}` });
        res.end();
      }
    }, async (base, requests) => {
      await assert.rejects(download(base, dest, { ...FAST, retries: 0 }), /broke off|incomplete/);
      phase = 2;
      await download(base, dest, { ...FAST, retries: 0, check: { sha256: sha256(buf) } });
      assert.deepEqual(fs.readFileSync(dest), buf);
      assert.equal(requests.length, 2);
      assert.equal(rangeStart(requests[1]), buf.length);
    });
  });
});

test('a plain not-there answer fails at once, without tries', async () => {
  await inTmp(async (dest) => {
    await withServer((req, res) => {
      res.writeHead(404);
      res.end('no');
    }, async (base, requests) => {
      await assert.rejects(download(base, dest, FAST), /answered 404 for \/file\.bin Try again\./);
      assert.equal(requests.length, 1);
      assert.ok(!fs.existsSync(dest + '.part'));
    });
  });
});
