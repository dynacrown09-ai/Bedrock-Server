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
    getBoundingClientRect() { return { left: 0, top: 0, width: this.width, height: this.height }; },
  };
}
let image = null;
let frames = 0;
let bytesPerFrame = [];
const canvas = Object.assign(target('canvas'), {
  width: 154, height: 252,
  getContext() {
    return {
      createImageData(w, h) { return { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) }; },
      putImageData(img) { image = img; frames++; },
    };
  },
});
const elements = { c: canvas, status: target('status'), kb: target('kb'), snd: target('snd') };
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
    this.addEventListener('message', e => { if (typeof e.data !== 'string') bytesPerFrame.push(e.data.byteLength); });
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
check('size is the phone view', image && image.width === 154 && image.height === 252);

await tap(77, 130);                       // unlock
check('decoded picture equals the drawn one (home)', await matches());
const idle = await rate(1500);
check('a still screen sends next to nothing', idle.fps <= 4, idle.fps + ' frames/s');

await tap(77, 162);                       // Bricks: middle column, third row of the grid
await sleep(200);
key(' ', 'Space');
keyUp(' ', 'Space');
key('ArrowRight', 'ArrowRight');
const bricks = await rate(2000);
keyUp('ArrowRight', 'ArrowRight');
check('Brick Breaker runs smoothly', bricks.fps >= (mode === 'ws' ? 50 : 20), bricks.fps + ' frames/s, ' + bricks.avg + ' bytes each');

key('Escape', 'Escape');
await sleep(200);
await tap(115, 162);                      // Munch: right column, third row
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
check('back on the home screen, still in step', await matches());

console.log(failed ? failed + ' failed' : 'all passed');
process.exit(failed ? 1 : 0);
