// Runs the script of page.html outside a browser, against a running preview, and checks that
// the picture it decodes is the picture the server drew, that keys reach the games, and how
// many frames arrive. Usage: node preview/test/page-test.mjs [http://localhost:8080] [ws|poll]
import { readFileSync } from 'node:fs';
import { crc32 } from 'node:zlib';

const origin = process.argv[2] || 'http://localhost:8080';
const mode = process.argv[3] || 'ws';
const html = readFileSync(new URL('../src/com/dynacrown/pocketphone/preview/page.html', import.meta.url), 'utf8');
const script = html.slice(html.indexOf('<script>') + 8, html.indexOf('</script>'));

let failed = 0;
function check(what, ok, detail = '') {
  if (!ok) failed++;
  console.log((ok ? 'ok   ' : 'FAIL ') + what + (detail ? '  ' + detail : ''));
}
const sleep = ms => new Promise(r => setTimeout(r, ms));

// ---- a pretend page
const handlers = {};
function target(name) {
  return {
    addEventListener(type, fn) { (handlers[name + ':' + type] ||= []).push(fn); },
    setPointerCapture() {}, focus() {}, textContent: '', value: '', dataset: {}, tagName: name.toUpperCase(),
    getBoundingClientRect() { return { left: 0, top: 0, width: 154, height: 252 }; },
  };
}
let image = null;
let frames = 0;
let bytesPerFrame = [];
let worldMessages = [];
const canvas = Object.assign(target('canvas'), {
  width: 154, height: 252,
  getContext() {
    return {
      createImageData(w, h) { return { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) }; },
      putImageData(img) { image = img; frames++; },
    };
  },
});
const elements = { c: canvas, status: target('status'), kb: target('kb'), snd: target('snd'), mic: target('mic'), say: target('say'),
  clip: target('clip'), cliptext: target('cliptext'), clipcopy: target('clipcopy'), clipclose: target('clipclose') };
const document = Object.assign(target('document'), {
  getElementById: id => elements[id],
  querySelectorAll: () => [],
  hidden: false,
});
const u = new URL(origin);
const location = { protocol: u.protocol, host: u.host, pathname: '/' };
class CountingSocket extends WebSocket {
  constructor(url) {
    super(url);
    this.addEventListener('message', e => {
      if (typeof e.data === 'string') return;
      // A message that starts with 2 says where the pretend player is, 3 answers a ping, 4 says the
      // phone copied something, 5 is the sound of a call; the others are pictures.
      const kind = new Uint8Array(e.data)[0];
      if (kind === 2) worldMessages.push(String.fromCharCode(...new Uint8Array(e.data).subarray(1)));
      else if (kind !== 3 && kind !== 4 && kind !== 5) bytesPerFrame.push(e.data.byteLength);
    });
  }
}
const window = Object.assign(target('window'), { WebSocket: mode === 'ws' ? CountingSocket : undefined });
const fetchFrom = (path, opts) => fetch(new URL(path, origin), opts);
new Function('document', 'window', 'location', 'WebSocket', 'fetch', 'performance', 'setTimeout', 'setInterval', script)(
  document, window, location, CountingSocket, fetchFrom, performance, setTimeout, setInterval);

function fire(name, type, e) { (handlers[name + ':' + type] || []).forEach(fn => fn(Object.assign({ preventDefault() {}, target: document }, e))); }
const key = (k, code) => { fire('document', 'keydown', { key: k, code }); };
const keyUp = (k, code) => { fire('document', 'keyup', { key: k, code }); };
async function tap(x, y) {
  fire('canvas', 'pointerdown', { button: 0, clientX: x, clientY: y, pointerType: 'mouse' });
  await sleep(60);
  fire('canvas', 'pointerup', { clientX: x, clientY: y, pointerType: 'mouse' });
  await sleep(150);
}
function sum() {
  const rgb = Buffer.alloc(image.width * image.height * 3);
  for (let i = 0, j = 0; i < image.data.length; i += 4) { rgb[j++] = image.data[i]; rgb[j++] = image.data[i + 1]; rgb[j++] = image.data[i + 2]; }
  return crc32(rgb).toString(16);
}
async function matches() {
  // The clock on the phone changes about once a second, so allow a few tries.
  for (let i = 0; i < 12; i++) {
    const res = await fetchFrom('frame.png');
    await res.arrayBuffer();
    await sleep(120);
    if (res.headers.get('x-sum') === sum()) return true;
  }
  return false;
}
async function rate(ms) {
  const f0 = frames, b0 = bytesPerFrame.length;
  await sleep(ms);
  const sizes = bytesPerFrame.slice(b0);
  const avg = sizes.length ? Math.round(sizes.reduce((a, b) => a + b, 0) / sizes.length) : 0;
  return { fps: Math.round((frames - f0) * 1000 / ms), avg };
}

await sleep(800);
check('first picture arrives', image !== null, mode);
check('size is the phone view', image && image.width === 308 && image.height === 504);

await tap(77, 130);                       // unlock
// A new phone asks to sign in to Dyna Cloud before anything else: make up a password, twice.
for (const part of ['lava-bucket9', 'lava-bucket9']) {
  for (const ch of part) { key(ch, ''); keyUp(ch, ''); }
  key('Enter', 'Enter');
  keyUp('Enter', 'Enter');
  await sleep(200);
}
await sleep(700);
// The clock on the home screen ticks; compare on a screen where nothing moves.
key('ArrowRight', 'ArrowRight');
keyUp('ArrowRight', 'ArrowRight');
await sleep(700);
await tap(39, 78);
await sleep(200);
check('decoded picture equals the drawn one (a game waiting to start)', await matches());
key('Escape', 'Escape');
await sleep(300);
key('ArrowLeft', 'ArrowLeft');
keyUp('ArrowLeft', 'ArrowLeft');
await sleep(700);
const home = await rate(2000);
check('a home screen that stands still sends next to nothing', home.fps <= 3, home.fps + ' frames/s');

// ---- the world behind the phone: drawn by the page, from a few numbers
if (mode === 'ws') {
  const n0 = worldMessages.length;
  await sleep(2000);
  const got = worldMessages.slice(n0);
  check('the page is told where the player is, about five times a second', got.length >= 6 && got.length <= 14, got.length + ' in 2 s, ' + (got[0] || '').length + ' bytes each');
  const first = (got[0] || '').split(' ').map(Number), last = (got[got.length - 1] || '').split(' ').map(Number);
  check('the player walks', first.length === 9 && Math.hypot(last[0] - first[0], last[1] - first[1]) > 2, first.slice(0, 3).join(' ') + ' -> ' + last.slice(0, 3).join(' '));
} else {
  const res = await fetchFrom('poll?c=worldtest&v=1');
  await res.arrayBuffer();
  check('the place of the player comes with every answer', (res.headers.get('x-world') || '').split(' ').length === 9, res.headers.get('x-world'));
}
{
  // The page and the camera draw the world with two copies of the same code. They must agree.
  const a = html.indexOf('  function makeWorld() {'), b = html.indexOf('  // Where the pretend player is.');
  const land = new Function(html.slice(a, b) + '\nreturn makeWorld;')()();
  const w = 200, h = 150;
  let wrong = 0, slowest = 0;
  for (const [x, z, yaw, dim, clock] of [[128.5, -342.5, 205, 0, 6000], [140.2, -330.7, 91.5, 0, 11800], [100.1, -300.3, 300, 0, 18000], [128.5, -342.5, 205, 1, 6000], [90.5, -310.5, 12, 2, 6000]]) {
    const out = new Uint32Array(w * h);
    land.render(out, w, h, x, z, yaw, dim, clock, false);
    const t0 = performance.now();
    land.render(out, w, h, x, z, yaw, dim, clock, false);
    slowest = Math.max(slowest, performance.now() - t0);
    const res = await fetchFrom(`world.rgb?w=${w}&h=${h}&x=${x}&z=${z}&yaw=${yaw}&dim=${dim}&clock=${clock}`);
    const rgb = new Uint8Array(await res.arrayBuffer());
    for (let i = 0; i < w * h; i++) {
      const o = out[i];
      if ((o & 255) !== rgb[i * 3] || (o >> 8 & 255) !== rgb[i * 3 + 1] || (o >> 16 & 255) !== rgb[i * 3 + 2]) wrong++;
    }
  }
  check('the world of the page is the world the camera films', wrong === 0, wrong + ' pixels differ; slowest picture ' + slowest.toFixed(1) + ' ms');
}

// ---- the camera: a live viewfinder, twenty pictures a second
await tap(81, 208);
await sleep(400);
const finder = await rate(2000);
check('the camera shows the world live', finder.fps >= 15 && finder.fps <= 24, finder.fps + ' frames/s, ' + finder.avg + ' bytes each');
await tap(102, 152);                      // VIDEO
key(' ', 'Space');
keyUp(' ', 'Space');
await sleep(1500);
key(' ', 'Space');
keyUp(' ', 'Space');
await sleep(300);
key('Escape', 'Escape');
await sleep(300);

key('ArrowRight', 'ArrowRight');           // the games are on the second home page
keyUp('ArrowRight', 'ArrowRight');
await sleep(700);
await tap(39, 78);                        // Bricks: first icon
await sleep(200);
key(' ', 'Space');
keyUp(' ', 'Space');
key('ArrowRight', 'ArrowRight');
const bricks = await rate(2000);
keyUp('ArrowRight', 'ArrowRight');
check('Brick Breaker runs smoothly', bricks.fps >= (mode === 'ws' ? 50 : 20), bricks.fps + ' frames/s, ' + bricks.avg + ' bytes each');

key('Escape', 'Escape');
await sleep(200);
await tap(77, 78);                        // Munch: second icon
await sleep(200);
key('d', 'KeyD');
keyUp('d', 'KeyD');
const munch = await rate(2000);
// Munch moves less than a pixel per frame, so not every frame differs from the one before.
check('Munch runs smoothly', munch.fps >= (mode === 'ws' ? 40 : 20), munch.fps + ' frames/s, ' + munch.avg + ' bytes each');
key('p', 'KeyP');
keyUp('p', 'KeyP');
await sleep(400);
check('decoded picture equals the drawn one (paused game)', await matches());
key('Escape', 'Escape');
await sleep(300);

// ---- lines of different quality. Settings shows three moving wallpapers: a steady 60 pictures a second.
if (mode === 'ws') {
  key('ArrowLeft', 'ArrowLeft');
  keyUp('ArrowLeft', 'ArrowLeft');
  await sleep(700);
  await tap(77, 160);
  await sleep(300);
  const steady = await rate(1500);
  check('Settings with moving wallpapers gives a steady stream', steady.fps >= 50, steady.fps + ' frames/s');

  // answer(frame, ack) decides when a picture counts as shown.
  async function reader(answer, ms) {
    const sock = new WebSocket(origin.replace(/^http/, 'ws') + '/ws');
    sock.binaryType = 'arraybuffer';
    const seen = { got: 0, waiting: 0, most: 0, late: false };
    sock.addEventListener('message', e => {
      // Pictures are kinds 0 and 1, with 8 added when sent at half the size; 2 to 5 are other news.
      const kind = new Uint8Array(e.data)[0];
      if (typeof e.data === 'string' || (kind >= 2 && kind <= 5)) return;
      seen.waiting++;
      if (seen.late) { seen.got++; seen.most = Math.max(seen.most, seen.waiting); }
      answer(() => { seen.waiting--; if (sock.readyState === 1) sock.send('a'); });
    });
    await sleep(ms - 3000);
    seen.late = true;                      // judge the last three seconds, when it has settled
    await sleep(3000);
    sock.close();
    return { fps: Math.round(seen.got / 3), most: seen.most };
  }

  // A browser that can show only ten pictures a second: one after the other, 100 ms each.
  let busyUntil = 0;
  const slow = await reader(ack => {
    busyUntil = Math.max(busyUntil, performance.now()) + 100;
    setTimeout(ack, busyUntil - performance.now());
  }, 7000);
  check('a slow browser gets fewer pictures instead of a queue of old ones', slow.fps >= 6 && slow.fps <= 16 && slow.most <= 6,
    slow.fps + ' frames/s, at most ' + slow.most + ' waiting');

  // A browser far away: every answer takes 300 ms, but the line carries everything.
  const far = await reader(ack => setTimeout(ack, 300), 6000);
  check('a far-away browser still gets every picture', far.fps >= 45, far.fps + ' frames/s, ' + far.most + ' on the way');

  // The line's delay can be measured.
  const sock = new WebSocket(origin.replace(/^http/, 'ws') + '/ws');
  sock.binaryType = 'arraybuffer';
  const answer = await new Promise(resolve => {
    sock.addEventListener('open', () => sock.send('ping 42'));
    sock.addEventListener('message', e => { const b = new Uint8Array(e.data); if (b[0] === 3) resolve(String.fromCharCode(...b.subarray(1))); });
    setTimeout(() => resolve('nothing'), 2000);
  });
  sock.close();
  check('a ping is answered', answer === '42', answer);
  key('Escape', 'Escape');
  await sleep(300);
}

console.log(failed ? failed + ' failed' : 'all passed');
process.exit(failed ? 1 : 0);
