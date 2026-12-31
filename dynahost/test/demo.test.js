'use strict';
// DynaHost's own logic, tried against the stand-in server (core/demo): everything except the
// downloads and a real Minecraft server, which test/real.js tries on a computer with internet.
// Needs Java to run the stand-in: on the PATH, or named in DYNAHOST_JAVA.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const yazl = require('yazl');
const { App } = require('../core/api');
const { diagnose } = require('../core/servers');
const { javaFor, compareVersions, neoToMinecraft } = require('../core/software');
const { listZip } = require('../core/zip');

const home = fs.mkdtempSync(path.join(os.tmpdir(), 'dynahost-test-'));
const app = new App({ home, demo: true, javaPath: process.env.DYNAHOST_JAVA || 'java' });
let base;

async function call(method, url, body, raw) {
  const res = await fetch(base + url, { method, headers: raw ? {} : { 'Content-Type': 'application/json' }, body: raw || (body ? JSON.stringify(body) : undefined), duplex: raw ? 'half' : undefined });
  const data = await res.json();
  return { status: res.status, data };
}
const ok = async (method, url, body, raw) => {
  const r = await call(method, url, body, raw);
  assert.equal(r.status, 200, `${method} ${url}: ${JSON.stringify(r.data)}`);
  return r.data;
};
async function until(what, check, ms = 20000) {
  const end = Date.now() + ms;
  for (;;) {
    const v = await check();
    if (v) return v;
    if (Date.now() > end) throw new Error(`waited in vain for: ${what}`);
    await new Promise((r) => setTimeout(r, 100));
  }
}
const state = async (id) => (await ok('GET', `/api/servers/${id}`)).state;
const consoleText = async (id) => (await ok('GET', `/api/servers/${id}/console`)).lines.map((l) => l.text).join('\n');
const zipOf = (entries) =>
  new Promise((resolve) => {
    const z = new yazl.ZipFile();
    for (const [name, text] of Object.entries(entries)) z.addBuffer(Buffer.from(text), name);
    const chunks = [];
    z.outputStream.on('data', (c) => chunks.push(c)).on('end', () => resolve(Buffer.concat(chunks)));
    z.end();
  });

test.before(async () => {
  await app.listen();
  base = `http://127.0.0.1:${app.port}`;
});
test.after(async () => {
  await app.close();
  fs.rmSync(home, { recursive: true, force: true });
});

test('versions are put in order and matched to their Java', () => {
  assert.deepEqual(['1.21.9', '26.1', '1.21.10', '1.8'].sort(compareVersions), ['26.1', '1.21.10', '1.21.9', '1.8']);
  assert.deepEqual(['26.1.2', '1.21.4', '1.20.5', '1.20.4', '1.17', '1.16.5'].map(javaFor), [25, 21, 21, 17, 17, 8]);
  assert.equal(neoToMinecraft('21.4.130'), '1.21.4');
  assert.equal(neoToMinecraft('21.0.167'), '1.21');
  assert.equal(neoToMinecraft('26.1.2.7'), '26.1.2');
});

test('the usual troubles are named in plain words', () => {
  const lines = (t) => t.split('\n').map((text) => ({ text }));
  assert.match(diagnose(lines('**** FAILED TO BIND TO PORT!'), 1), /port/i);
  assert.match(diagnose(lines('java.lang.OutOfMemoryError: Java heap space'), 1), /memory/i);
  assert.match(diagnose(lines('java.lang.UnsupportedClassVersionError: x has been compiled by a more recent version of the Java Runtime'), 1), /Java/);
  assert.match(diagnose(lines('You need to agree to the EULA in order to run the server.'), 0), /EULA/);
  assert.match(diagnose(lines('nothing telling'), 3), /exit code 3/);
});

let id;
test('a server cannot be made without a name, a version, or the EULA', async () => {
  const s = await ok('GET', '/api/state');
  assert.equal(s.demo, true);
  assert.ok(s.software.some((x) => x.id === 'paper'));
  const good = { name: 'Test Realm', software: 'paper', version: '26.1.2', ram: 1024, port: 25570, eula: true };
  assert.match((await call('POST', '/api/servers', { ...good, name: ' ' })).data.error, /name/);
  assert.match((await call('POST', '/api/servers', { ...good, version: '' })).data.error, /version/);
  assert.match((await call('POST', '/api/servers', { ...good, eula: false })).data.error, /EULA/);
  assert.match((await call('POST', '/api/servers', { ...good, ram: 100 })).data.error, /512/);
  assert.match((await call('POST', '/api/servers', { ...good, port: 80 })).data.error, /port/i);
  assert.match((await call('POST', '/api/servers', { ...good, software: 'fabric', preset: 'skyblock' })).data.error, /Paper/);
  assert.match((await call('POST', '/api/servers', { ...good, version: '1.21.4', preset: 'skyblock' })).data.error, /26\.1/);
  assert.equal((await ok('GET', '/api/state')).servers.length, 0);
});

test('a server is made, with Bedrock players and SkyBlock set up', async () => {
  const made = await ok('POST', '/api/servers', { name: 'Test Realm', software: 'paper', version: '26.1.2', ram: 1024, port: 25570, eula: true, preset: 'skyblock', bedrock: true, maxPlayers: 7 });
  id = made.id;
  assert.equal(made.state, 'installing');
  await until('the setup to finish', async () => (await state(id)) === 'stopped');
  const dir = path.join(home, 'servers', id);
  assert.ok(fs.existsSync(path.join(dir, 'server.jar')));
  assert.match(fs.readFileSync(path.join(dir, 'eula.txt'), 'utf8'), /eula=true/);
  const props = fs.readFileSync(path.join(dir, 'server.properties'), 'utf8');
  assert.match(props, /server-port=25570/);
  assert.match(props, /max-players=7/);
  for (const f of ['plugins/Geyser-Spigot.jar', 'plugins/floodgate-spigot.jar', 'plugins/BentoBox.jar', 'plugins/BentoBox/addons/BSkyBlock.jar']) assert.ok(fs.existsSync(path.join(dir, f)), f);
  const view = await ok('GET', `/api/servers/${id}`);
  assert.equal(view.bedrock, true);
  assert.equal(view.playCommand, '/island');
  assert.match((await call('POST', '/api/servers', { name: 'Other', software: 'vanilla', version: '1.21.4', ram: 1024, port: 25570, eula: true })).data.error, /already the port/);
});

test('it starts, shows its console, takes commands, and notices players', async () => {
  await ok('POST', `/api/servers/${id}/start`);
  await until('the server to be up', async () => (await state(id)) === 'running');
  assert.match(await consoleText(id), /Done \(/);
  assert.match((await call('POST', `/api/servers/${id}/start`)).data.error, /busy/);
  await ok('POST', `/api/servers/${id}/command`, { text: '/say hello there' });
  await until('the answer', async () => /\[Server\] hello there/.test(await consoleText(id)));
  await ok('POST', `/api/servers/${id}/command`, { text: 'join Notch' });
  await until('the player', async () => (await ok('GET', `/api/servers/${id}`)).players.includes('Notch'));
  // A player who types what a join looks like does not become a second player.
  app.manager.take(app.manager.get(id), '[12:00:00 INFO]: <Notch> Herobrine joined the game', 'out');
  assert.deepEqual((await ok('GET', `/api/servers/${id}`)).players, ['Notch']);
  const use = await ok('GET', `/api/servers/${id}/usage`);
  assert.ok(use.memory > 0, 'memory is measured');
});

test('players: admin, guest list, ban, kick', async () => {
  const act = (action, name) => ok('POST', `/api/servers/${id}/players`, { action, name });
  await act('op', 'Notch');
  await act('allow', 'Alex_2');
  await act('ban', 'Griefer');
  await until('the lists', async () => {
    const p = await ok('GET', `/api/servers/${id}/players`);
    return p.admins.includes('Notch') && p.allowed.includes('Alex_2') && p.banned.includes('Griefer') && p.online.includes('Notch');
  });
  await act('pardon', 'Griefer');
  await act('kick', 'Notch');
  await until('the kick', async () => {
    const p = await ok('GET', `/api/servers/${id}/players`);
    return !p.banned.includes('Griefer') && !p.online.includes('Notch');
  });
  assert.match((await call('POST', `/api/servers/${id}/players`, { action: 'op', name: 'bad name; stop' })).data.error, /not a player name/);
});

let backup;
test('a backup is made while it runs, and put back when it is stopped', async () => {
  backup = await ok('POST', `/api/servers/${id}/backups`, { label: 'first' });
  assert.match(backup.name, /first\.zip$/);
  assert.deepEqual(backup.worlds, ['world', 'world_nether', 'world_the_end']);
  const text = await consoleText(id);
  assert.match(text, /> save-off/);
  assert.match(text, /> save-on/);
  const names = await listZip(path.join(home, 'backups', id, backup.name));
  assert.ok(names.includes('world/level.dat') && names.includes('world_nether/region/r.0.0.mca'));
  assert.match((await call('POST', `/api/servers/${id}/backups/restore`, { name: backup.name })).data.error, /Stop the server/);
});

test('it stops when asked, and the world is saved', async () => {
  await ok('POST', `/api/servers/${id}/stop`);
  await until('the stop', async () => (await state(id)) === 'stopped');
  assert.match(await consoleText(id), /All dimensions are saved/);
  assert.match((await call('POST', `/api/servers/${id}/command`, { text: 'list' })).data.error, /not running/);
});

test('the backup comes back over a changed world', async () => {
  const level = path.join(home, 'servers', id, 'world', 'level.dat');
  const before = fs.readFileSync(level, 'utf8');
  fs.writeFileSync(level, 'ruined');
  fs.writeFileSync(path.join(home, 'servers', id, 'world', 'extra.txt'), 'x');
  await ok('POST', `/api/servers/${id}/backups/restore`, { name: backup.name });
  assert.equal(fs.readFileSync(level, 'utf8'), before);
  assert.ok(!fs.existsSync(path.join(home, 'servers', id, 'world', 'extra.txt')));
  assert.match((await call('POST', `/api/servers/${id}/backups/restore`, { name: '../../x.zip' })).data.error, /no backup/);
});

test('a world from a zip becomes the server\'s world, and the old one is kept', async () => {
  const zip = await zipOf({ 'My World/level.dat': 'imported', 'My World/region/r.0.0.mca': 'r', 'My World/session.lock': 'l', 'readme.txt': 'hi' });
  const done = await ok('POST', `/api/servers/${id}/world?name=w.zip`, null, zip);
  assert.equal(done.world, 'world');
  assert.match(done.kept, /before import/);
  const dir = path.join(home, 'servers', id);
  assert.equal(fs.readFileSync(path.join(dir, 'world', 'level.dat'), 'utf8'), 'imported');
  assert.ok(!fs.existsSync(path.join(dir, 'world_nether')));
  assert.ok(!fs.existsSync(path.join(dir, 'readme.txt')));
  assert.match((await call('POST', `/api/servers/${id}/world?name=w.zip`, null, await zipOf({ 'a.txt': 'no world' }))).data.error, /no Minecraft world/);
  assert.match((await call('POST', `/api/servers/${id}/world?name=w.zip`, null, await zipOf({ 'w/level.dat': 'b', 'w/db/CURRENT': 'b' }))).data.error, /Bedrock world/);
  assert.match((await call('POST', `/api/servers/${id}/world?name=w.zip`, null, Buffer.from('not a zip at all'))).data.error, /not a zip/);
  // A zip that tries to write outside the folder is refused and writes nothing there.
  const evil = await zipOf({ 'w/level.dat': 'x', 'w/region/r': 'x' });
  const patched = Buffer.from(evil.toString('latin1').replaceAll('w/region/r', 'w/../../ev'), 'latin1');
  const r = await call('POST', `/api/servers/${id}/world?name=w.zip`, null, patched);
  assert.equal(r.status, 400);
  assert.match(r.data.error, /outside its own folder/);
  assert.ok(!fs.existsSync(path.join(home, 'servers', id, 'ev')) && !fs.existsSync(path.join(home, 'servers', 'ev')) && !fs.existsSync(path.join(home, 'ev')));
});

test('files: look, read, change, and never leave the folder', async () => {
  const list = await ok('GET', `/api/servers/${id}/files?path=`);
  assert.ok(list.items.find((f) => f.name === 'server.properties' && f.text));
  assert.ok(list.items[0].dir, 'folders come first');
  const file = await ok('GET', `/api/servers/${id}/file?path=server.properties`);
  await ok('PUT', `/api/servers/${id}/file`, { path: 'server.properties', text: file.text + 'motd=Edited by hand\n' });
  assert.equal((await ok('GET', `/api/servers/${id}/settings`)).motd, 'Edited by hand');
  for (const bad of ['../../../etc/passwd', '..\\..\\x', '/etc/passwd/../../..']) {
    const r = await call('GET', `/api/servers/${id}/file?path=${encodeURIComponent(bad)}`);
    assert.equal(r.status, 400, bad);
  }
  assert.match((await call('PUT', `/api/servers/${id}/file`, { path: '../escaped.txt', text: 'x' })).data.error, /outside/);
  assert.ok(!fs.existsSync(path.join(home, 'servers', 'escaped.txt')));
  await ok('POST', `/api/servers/${id}/upload?path=plugins&name=${encodeURIComponent('..\\..\\My Plugin.jar')}`, null, Buffer.from('jar'));
  assert.ok(fs.existsSync(path.join(home, 'servers', id, 'plugins', '.._.._My Plugin.jar')) || fs.existsSync(path.join(home, 'servers', id, 'plugins', 'My Plugin.jar')));
  await ok('POST', `/api/servers/${id}/files/mkdir`, { path: 'notes' });
  await ok('PUT', `/api/servers/${id}/file`, { path: 'notes/a.txt', text: 'one' });
  await ok('POST', `/api/servers/${id}/files/rename`, { path: 'notes/a.txt', name: 'b.txt' });
  assert.equal((await ok('GET', `/api/servers/${id}/file?path=notes/b.txt`)).text, 'one');
  await ok('POST', `/api/servers/${id}/files/delete`, { path: 'notes' });
  assert.ok(!fs.existsSync(path.join(home, 'servers', id, 'notes')));
  assert.match((await call('POST', `/api/servers/${id}/files/delete`, { path: 'dynahost.json' })).data.error, /needs this file/);
});

test('add-ons: found, installed, switched off and on, removed', async () => {
  const found = await ok('GET', `/api/servers/${id}/addons/search?q=perm`);
  assert.equal(found.example, true);
  assert.equal(found.hits[0].slug, 'luckperms');
  await ok('POST', `/api/servers/${id}/addons/install`, { project: 'luckperms', title: 'LuckPerms' });
  let list = await ok('GET', `/api/servers/${id}/addons`);
  const lp = list.items.find((a) => a.title === 'LuckPerms');
  assert.ok(lp && lp.enabled);
  await ok('POST', `/api/servers/${id}/addons/toggle`, { file: lp.file, enabled: false });
  list = await ok('GET', `/api/servers/${id}/addons`);
  assert.equal(list.items.find((a) => a.title === 'LuckPerms').enabled, false);
  assert.ok(fs.existsSync(path.join(home, 'servers', id, 'plugins', lp.file + '.disabled')));
  await ok('POST', `/api/servers/${id}/addons/toggle`, { file: lp.file + '.disabled', enabled: true });
  await ok('POST', `/api/servers/${id}/addons/remove`, { file: lp.file });
  assert.ok(!(await ok('GET', `/api/servers/${id}/addons`)).items.some((a) => a.title === 'LuckPerms'));
  await ok('POST', `/api/servers/${id}/bedrock`, { on: false });
  assert.ok(!fs.existsSync(path.join(home, 'servers', id, 'plugins', 'Geyser-Spigot.jar')));
  assert.equal((await ok('GET', `/api/servers/${id}`)).bedrock, false);
});

test('settings are kept, and what else stands in server.properties stays', async () => {
  const dir = path.join(home, 'servers', id);
  fs.appendFileSync(path.join(dir, 'server.properties'), 'my-own-line=stays\n');
  const s = await ok('GET', `/api/servers/${id}/settings`);
  const saved = await ok('PUT', `/api/servers/${id}/settings`, { ...s, name: 'Renamed', ram: 2048, port: 25571, difficulty: 'hard', maxPlayers: 12, whitelist: true, pvp: false, gamemode: 'nonsense' });
  assert.equal(saved.difficulty, 'hard');
  assert.equal(saved.gamemode, 'survival');
  const props = fs.readFileSync(path.join(dir, 'server.properties'), 'utf8');
  assert.match(props, /my-own-line=stays/);
  assert.match(props, /server-port=25571/);
  assert.match(props, /white-list=true/);
  assert.equal(props.match(/^motd=/gm).length, 1);
  assert.equal((await ok('GET', `/api/servers/${id}`)).name, 'Renamed');
});

test('a port another program holds is said before the server starts', async () => {
  const blocker = require('net').createServer().listen(25571, '0.0.0.0');
  await new Promise((r) => blocker.once('listening', r));
  const r = await call('POST', `/api/servers/${id}/start`);
  assert.match(r.data.error, /Port 25571 is in use/);
  await new Promise((r2) => blocker.close(r2));
});

test('a server that falls over is explained and started again', async () => {
  await ok('POST', `/api/servers/${id}/start`);
  await until('up', async () => (await state(id)) === 'running');
  await ok('POST', `/api/servers/${id}/command`, { text: 'crash' });
  await until('the crash to be seen', async () => (await ok('GET', `/api/servers/${id}`)).state === 'crashed');
  assert.match((await ok('GET', `/api/servers/${id}`)).problem, /ran out of memory/);
  await until('the new start', async () => (await state(id)) === 'running', 30000);
  await ok('POST', `/api/servers/${id}/kill`);
  await until('the end', async () => (await state(id)) === 'stopped');
});

test('a server is copied with its world, on a port of its own, and deleted', async () => {
  const copy = await ok('POST', `/api/servers/${id}/duplicate`);
  assert.notEqual(copy.port, 25571);
  assert.match(copy.name, /\(copy\)/);
  assert.equal(fs.readFileSync(path.join(home, 'servers', copy.id, 'world', 'level.dat'), 'utf8'), 'imported');
  assert.equal((await call('DELETE', `/api/servers/${copy.id}`)).status, 200);
  assert.ok(!fs.existsSync(path.join(home, 'servers', copy.id)));
  assert.equal((await call('GET', `/api/servers/${copy.id}`)).status, 400);
});

test('a mod pack makes a Fabric server with its mods', async () => {
  const made = await ok('POST', '/api/modpack', { project: 'adrenaserver', ram: 1024, port: 25580, eula: true });
  assert.equal(made.software, 'fabric');
  await until('the pack', async () => (await state(made.id)) === 'stopped');
  const list = await ok('GET', `/api/servers/${made.id}/addons`);
  assert.equal(list.kind, 'mods');
  assert.equal(list.items.length, 4);
  assert.ok(list.items.some((a) => a.file === 'fabric-language-kotlin-1.0.0.jar'));
  assert.match((await call('POST', `/api/servers/${made.id}/bedrock`, { on: true })).data.error, /Paper or Purpur/);
});

test('mods of your own: named before the start, and checked against what the server loaded', async () => {
  const fabric = (await ok('GET', '/api/state')).servers.find((x) => x.software === 'fabric');
  const put = async (name, entries) => ok('POST', `/api/servers/${fabric.id}/upload?path=mods&name=${encodeURIComponent(name)}`, null, await zipOf(entries));
  await put('dynarealm-login-1.0.0+mc26.4.jar', { 'fabric.mod.json': JSON.stringify({ id: 'realmlogin', name: 'Dyna Realm sign-in', version: '1.0.0', depends: { minecraft: '~26.4' } }) });
  await put('Chunky-Paper-1.5.jar', { 'plugin.yml': 'name: Chunky\nversion: 1.5\nmain: x.Y\n' });
  await put('pretty-shaders.jar', { 'fabric.mod.json': JSON.stringify({ id: 'prettyshaders', name: 'Pretty Shaders', version: '2.0', environment: 'client' }) });
  await ok('POST', `/api/servers/${fabric.id}/upload?path=mods&name=broken.jar`, null, Buffer.from('this is not a jar'));
  let list = (await ok('GET', `/api/servers/${fabric.id}/addons`)).items;
  const by = (file) => list.find((a) => a.file === file);
  assert.equal(by('dynarealm-login-1.0.0+mc26.4.jar').title, 'Dyna Realm sign-in');
  assert.equal(by('dynarealm-login-1.0.0+mc26.4.jar').version, '1.0.0');
  assert.equal(by('dynarealm-login-1.0.0+mc26.4.jar').problem, null);
  assert.equal(by('dynarealm-login-1.0.0+mc26.4.jar').loaded, null);
  assert.match(by('Chunky-Paper-1.5.jar').problem, /plugin for Paper.*Fabric server loads Fabric mods/);
  assert.match(by('pretty-shaders.jar').problem, /player's own game only/);
  assert.match(by('broken.jar').problem, /damaged/);
  await ok('POST', `/api/servers/${fabric.id}/addons/toggle`, { file: 'lithium-1.0.0.jar', enabled: false });
  await ok('POST', `/api/servers/${fabric.id}/start`);
  await until('up', async () => (await state(fabric.id)) === 'running');
  await until('the report', async () => /DynaHost: the server loaded/.test(await consoleText(fabric.id)));
  const text = await consoleText(fabric.id);
  assert.match(text, /DynaHost: 7 mods in the "mods" folder \(and 1 switched off\):/);
  assert.match(text, / {3}on {3}Dyna Realm sign-in 1\.0\.0 \(dynarealm-login-1\.0\.0\+mc26\.4\.jar\) · says it is for Minecraft ~26\.4/);
  assert.match(text, / {3}off {2}lithium/);
  assert.match(text, / {3}!! {3}Chunky 1\.5 \(Chunky-Paper-1\.5\.jar\): This is a plugin/);
  assert.match(text, /\t- realmlogin 1\.0\.0/, 'the server itself lists the mod');
  assert.match(text, /DynaHost: the server loaded \d mods: .*Dyna Realm sign-in/);
  assert.match(text, /DynaHost: the server never named "Chunky" \(Chunky-Paper-1\.5\.jar\), so it is most likely NOT loaded\. This is a plugin/);
  list = (await ok('GET', `/api/servers/${fabric.id}/addons`)).items;
  assert.equal(by('dynarealm-login-1.0.0+mc26.4.jar').loaded, true);
  assert.equal(by('fabric-api-1.0.0.jar').loaded, true);
  assert.equal(by('Chunky-Paper-1.5.jar').loaded, false);
  assert.equal(by('broken.jar').loaded, false);
  assert.equal(by('pretty-shaders.jar').loaded, false);
  assert.match(text, /DynaHost: the server loaded 4 mods: .*Dyna Realm sign-in/);
  assert.match(text, /fabric-language-kotlin/);
  assert.equal(by('lithium-1.0.0.jar.disabled').loaded, null);
  await ok('POST', `/api/servers/${fabric.id}/stop`);
  await until('down', async () => (await state(fabric.id)) === 'stopped');
  assert.equal((await ok('GET', `/api/servers/${fabric.id}/addons`)).items.find((a) => a.file === 'fabric-api-1.0.0.jar').loaded, null);
  for (const f of ['Chunky-Paper-1.5.jar', 'pretty-shaders.jar', 'broken.jar']) await ok('POST', `/api/servers/${fabric.id}/addons/remove`, { file: f });
});

test('servers are found again when DynaHost is opened anew', async () => {
  const again = new App({ home, demo: true });
  const names = again.manager.list().map((s) => s.name).sort();
  assert.deepEqual(names, ['Adrenaserver', 'Renamed'].sort((a, b) => a.localeCompare(b)).map((n) => (n === 'Adrenaserver' ? 'adrenaserver' : n)).sort());
  assert.ok(again.manager.list().every((s) => s.state === 'stopped'));
});

test('outside the preview, only the app\'s own window is answered', async () => {
  const real = new App({ home: fs.mkdtempSync(path.join(os.tmpdir(), 'dynahost-auth-')) });
  await real.listen();
  const at = `http://127.0.0.1:${real.port}`;
  assert.equal((await fetch(`${at}/api/state`)).status, 403);
  assert.equal((await fetch(`${at}/`)).status, 403);
  assert.equal((await fetch(`${at}/api/state?t=${'0'.repeat(48)}`)).status, 403);
  const page = await fetch(real.url());
  assert.equal(page.status, 200);
  const cookie = page.headers.get('set-cookie').split(';')[0];
  assert.equal((await fetch(`${at}/api/state`, { headers: { Cookie: cookie } })).status, 200);
  assert.equal((await fetch(`${at}/api/state`, { headers: { Cookie: cookie, Origin: 'https://example.com' } })).status, 403);
  await real.close();
});
