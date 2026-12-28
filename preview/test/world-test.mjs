// Checks the part of page.html that draws the world behind the phone, outside a browser:
// that it keeps to its budget on fast and slow devices and on fast screens, that "low" and "off"
// do what they say, and that the same code starts up inside a worker.
// Usage: node preview/test/world-test.mjs
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const html = readFileSync(new URL('../src/com/dynacrown/pocketphone/preview/page.html', import.meta.url), 'utf8');
const from = html.indexOf('  function makeWorld() {'), to = html.indexOf('  const world = { sink');
const source = html.slice(from, to);

let failed = 0;
function check(what, ok, detail = '') {
  if (!ok) failed++;
  console.log((ok ? 'ok   ' : 'FAIL ') + what + (detail ? '  ' + detail : ''));
}

// A pretend device: its clock only moves when we say so, and drawing the world costs what we say.
function device({ hz = 60, msPerMegapixel = 0, realLand = false } = {}) {
  let clock = 1000;
  let pending = [];
  const performance = { now: () => clock };
  const requestAnimationFrame = f => { pending.push(f); };
  const { makeWorld, worldEngine } = new Function('performance', 'requestAnimationFrame', 'setTimeout',
    source + '\nreturn { makeWorld, worldEngine };')(performance, requestAnimationFrame, () => { throw new Error('timer not expected'); });
  const canvas = {
    width: 0, height: 0, draws: 0,
    getContext() {
      return {
        createImageData: (w, h) => ({ width: w, height: h, data: new Uint8ClampedArray(w * h * 4) }),
        putImageData() { canvas.draws++; },
      };
    },
  };
  const reports = [];
  const real = makeWorld();
  const land = realLand ? real : { render(px, w, h) { clock += w * h * msPerMegapixel / 1e6; } };
  const engine = worldEngine(land, canvas, r => reports.push(r));
  return {
    engine, canvas, reports,
    // Lets the screen refresh for so many seconds; returns the pictures drawn and the sizes used.
    run(seconds) {
      const before = canvas.draws;
      const sizes = new Set();
      const end = clock + seconds * 1000;
      let frame = clock;
      while (frame < end) {
        frame += 1000 / hz;
        clock = Math.max(clock, frame);       // a slow picture makes the next refresh late
        const due = pending;
        pending = [];
        due.forEach(f => f(clock));
        sizes.add(canvas.width + 'x' + canvas.height);
      }
      return { perSecond: (canvas.draws - before) / seconds, sizes: [...sizes] };
    },
  };
}
const walking = '128.5 -342.5 205.00 1 265000 0 0 3.200 6.000';
const standing = '128.5 -342.5 205.00 0 265000 0 0 3.200 6.000';

{
  const d = device({ msPerMegapixel: 12 });           // a fast computer: 1 ms for a fine picture
  d.engine.size(333);
  d.engine.state(walking);
  const start = d.run(1);
  check('starts at medium detail', d.canvas.width === 167 && d.canvas.height === 126, d.canvas.width + 'x' + d.canvas.height);
  check('30 pictures a second on a 60 Hz screen', Math.abs(start.perSecond - 30) <= 2, start.perSecond + '/s');
  d.run(8);
  check('a fast device moves up to fine detail', d.canvas.width === 333 && d.canvas.height === 252, d.canvas.width + 'x' + d.canvas.height);
  const later = d.run(30);
  check('and stays there', later.sizes.length === 1, later.sizes.join(' '));
  check('the engine reports once a second', d.reports.some(r => r.ready) && d.reports.filter(r => r.fps !== undefined).length >= 35);
  const last = d.reports[d.reports.length - 1];
  check('the report says what it costs', last.detail === 1 && last.fps >= 28 && last.fps <= 32 && Math.abs(last.cost - 1) < 0.3, JSON.stringify(last));
}
{
  const d = device({ msPerMegapixel: 480 });          // a slow phone: 40 ms for a fine picture
  d.engine.size(333);
  d.engine.state(walking);
  d.run(6);
  const settled = d.run(40);
  check('a slow device goes down to a detail it can afford', d.canvas.width === 111 && d.canvas.height === 84, d.canvas.width + 'x' + d.canvas.height);
  check('without going back and forth', settled.sizes.length === 1, settled.sizes.join(' '));
  const cost = d.canvas.width * d.canvas.height * 480 / 1e6;
  check('one picture then fits the budget of 6 ms', cost <= 6, cost.toFixed(1) + ' ms');
}
{
  const d = device({ msPerMegapixel: 4000 });         // hopeless: a third of a second for a fine picture
  d.engine.size(333);
  d.engine.state(walking);
  d.run(8);
  const r = d.run(20);
  check('a very slow device ends at the coarsest picture and keeps going', d.canvas.width === 84 && r.sizes.length === 1 && r.perSecond >= 15, d.canvas.width + ' wide, ' + r.perSecond + '/s');
}
{
  const d = device({ msPerMegapixel: 150 });          // in between: 12.6 ms fine, 3.2 ms medium
  d.engine.size(333);
  d.engine.state(walking);
  const all = d.run(60);
  check('a middling device stays at medium detail', all.sizes.length === 1 && d.canvas.width === 167, all.sizes.join(' '));
}
{
  const d = device({ hz: 144, msPerMegapixel: 12 });
  d.engine.size(333);
  d.engine.state(walking);
  const r = d.run(5);
  check('a 144 Hz screen does not make it draw more often', r.perSecond <= 31, r.perSecond + '/s');
}
{
  const d = device({ msPerMegapixel: 12 });
  d.engine.size(333);
  d.engine.state(standing);
  d.run(2);
  const still = d.run(5);
  check('standing still, a few pictures a second are enough', still.perSecond <= 5 && still.perSecond >= 3, still.perSecond + '/s');
  d.engine.state(standing.replace(' 265000 0 ', ' 277000 0 '));
  const before = d.canvas.draws;
  d.run(0.03);
  check('a new time of day shows at once', d.canvas.draws === before + 1);
  d.engine.mode('low');
  d.engine.state(walking);
  d.run(1);
  const low = d.run(5);
  check('"low" draws very coarse, 15 times a second', d.canvas.width === 84 && low.perSecond <= 17 && low.perSecond >= 13, d.canvas.width + ' wide, ' + low.perSecond + '/s');
  d.engine.mode('off');
  const off = d.run(5);
  check('"off" draws nothing', off.perSecond === 0);
  d.engine.mode('auto');
  const back = d.run(2);
  check('"auto" brings it back', back.perSecond >= 25, back.perSecond + '/s');
}
{
  const d = device({ realLand: true });
  d.engine.size(200);
  d.engine.state(walking);
  d.run(0.5);
  check('the real world draws through the engine', d.canvas.draws >= 10 && d.canvas.width === 100, d.canvas.draws + ' pictures');
}

// ---- inside a worker: the page builds the worker's script from the three functions, like this
{
  const { makeWorld, worldEngine, worldWorker } = new Function(source + '\nreturn { makeWorld, worldEngine, worldWorker };')();
  const script = makeWorld.toString() + '\n' + worldEngine.toString() + '\n(' + worldWorker.toString() + ')();';
  const posted = [];
  let clock = 0;
  const timers = [];
  const self = { postMessage: m => posted.push(m) };
  const sandbox = {
    self, performance: { now: () => clock }, setTimeout: (f, ms) => { timers.push({ at: clock + ms, f }); }, Math, Number, isNaN,
    Int32Array, Uint32Array, Infinity,
  };
  let error = null;
  let canvas = null;
  try {
    vm.runInNewContext(script, sandbox);
    canvas = {
      width: 300, height: 150, draws: 0,
      getContext: () => ({
        createImageData: (w, h) => ({ width: w, height: h, data: new Uint8ClampedArray(w * h * 4) }),
        putImageData() { canvas.draws++; },
      }),
    };
    self.onmessage({ data: { canvas } });
    self.onmessage({ data: { mode: 'auto' } });
    self.onmessage({ data: { size: 240 } });
    self.onmessage({ data: { state: walking } });
    for (let i = 0; i < 40; i++) {            // no requestAnimationFrame in this worker: timers drive it
      clock += 16;
      timers.splice(0).forEach(t => t.f());
    }
  } catch (e) {
    error = e;
  }
  check('the worker script runs on its own', !error, error ? String(error) : script.length + ' characters');
  check('the worker says it is alive, then that it draws', !!posted[0] && posted[0].alive === true && posted.some(m => m.ready), JSON.stringify(posted.slice(0, 3)));
  check('the worker draws the world', !!canvas && canvas.draws >= 10 && canvas.width === 120 && canvas.height === 126, canvas ? canvas.draws + ' pictures, ' + canvas.width + 'x' + canvas.height : '');
}

console.log(failed ? failed + ' failed' : 'all passed');
process.exit(failed ? 1 : 0);
