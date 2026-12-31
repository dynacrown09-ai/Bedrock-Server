'use strict';
// The real thing, on a computer with internet: DynaHost fetches real servers and real Java, starts
// them, talks to them and stops them. Run by the build on Windows (see .github/workflows/dynahost.yml);
// by hand: node test/real.js [home folder] [result file]. It takes ten minutes or more.
const fs = require('fs');
const os = require('os');
const path = require('path');
const { App } = require('../core/api');
const { compareVersions } = require('../core/software');

const home = path.resolve(process.argv[2] || fs.mkdtempSync(path.join(os.tmpdir(), 'dynahost-real-')));
const report = path.resolve(process.argv[3] || 'real-test.txt');
const only = (process.env.DYNAHOST_ONLY || '').split(',').filter(Boolean);
const lines = [];
let failed = 0;
function say(line) {
  lines.push(line);
  console.log(line);
  fs.writeFileSync(report, lines.join('\n') + '\n');
}
const ok = (what) => say(`ok   ${what}`);
const fail = (what) => {
  failed++;
  say(`FAIL ${what}`);
};
const check = (cond, what) => (cond ? ok(what) : fail(what));

const app = new App({ home });
const m = app.manager;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function until(what, test, ms) {
  const end = Date.now() + ms;
  for (;;) {
    const v = await test();
    if (v) return v;
    if (Date.now() > end) throw new Error(`waited ${Math.round(ms / 1000)} s in vain for ${what}`);
    await sleep(500);
  }
}
const text = (id) => m.get(id).lines.map((l) => l.text).join('\n');
const tail = (id, n = 25) => m.get(id).lines.slice(-n).map((l) => '       | ' + l.text).join('\n');

/** Makes a server, waits for its files, starts it, waits until it is up. */
async function bring(label, options) {
  const id = m.create(options).id;
  const t0 = Date.now();
  await until(`${label} to be set up`, () => ['stopped', 'broken'].includes(m.get(id).state), 15 * 60000);
  if (m.get(id).state === 'broken') throw new Error(`setting up failed: ${m.get(id).problem}`);
  ok(`${label}: set up in ${Math.round((Date.now() - t0) / 1000)} s (build ${m.get(id).meta.build})`);
  return id;
}
async function up(label, id) {
  const t0 = Date.now();
  await m.start(id);
  await until(`${label} to be up`, () => ['running', 'crashed', 'stopped'].includes(m.get(id).state), 10 * 60000);
  if (m.get(id).state !== 'running') throw new Error(`it did not come up: ${m.get(id).problem}\n${tail(id)}`);
  ok(`${label}: started, "Done" after ${Math.round((Date.now() - t0) / 1000)} s`);
}
async function down(label, id) {
  await m.stop(id);
  check(m.get(id).state === 'stopped', `${label}: stopped when asked (state ${m.get(id).state})`);
}

async function step(name, work) {
  if (only.length && !only.includes(name)) return;
  say(`--- ${name}`);
  let id = null;
  try {
    id = await work((x) => (id = x));
  } catch (e) {
    fail(`${name}: ${e.message}`);
  }
  // Whatever happened, nothing is left running for the next step.
  for (const s of m.servers.values()) {
    if (s.proc) {
      m.kill(s.meta.id);
      await until('the end', () => !s.proc, 30000).catch(() => {});
    }
  }
}

(async () => {
  say(`DynaHost real test on ${os.platform()} ${os.release()} (${os.arch()}), ${Math.round(os.totalmem() / 1073741824)} GB, node ${process.version}`);
  say(`home: ${home}`);
  const newest = {};
  await step('lists', async () => {
    for (const kind of ['paper', 'purpur', 'fabric', 'forge', 'neoforge', 'vanilla']) {
      try {
        const { versions } = await m.software.versions(kind);
        newest[kind] = versions[0];
        check(versions.length > 3, `${kind}: ${versions.length} versions, newest ${versions.slice(0, 4).join(', ')}`);
      } catch (e) {
        fail(`${kind}: no list of versions (${e.message})`);
      }
    }
  });
  let port = 25600;

  await step('paper', async (keep) => {
    const v = newest.paper;
    const islands = compareVersions(v, '26.1') <= 0;
    const id = keep(await bring(`Paper ${v}`, { name: 'Dyna Realm', software: 'paper', version: v, ram: 2048, port: port++, eula: true, preset: islands ? 'skyblock' : 'survival', bedrock: true }));
    const dir = m.get(id).dir;
    for (const f of ['plugins/Geyser-Spigot.jar', 'plugins/floodgate-spigot.jar']) check(fs.existsSync(path.join(dir, f)) && fs.statSync(path.join(dir, f)).size > 500000, `${f} is there (${fs.existsSync(path.join(dir, f)) ? fs.statSync(path.join(dir, f)).size : 0} bytes)`);
    if (islands) check(fs.existsSync(path.join(dir, 'plugins/BentoBox/addons/BSkyBlock.jar')), 'BentoBox and BSkyBlock are there');
    // A plugin from Modrinth, found by searching as the screen does.
    try {
      const found = await app.addons.search(id, 'chunky');
      check(found.hits.length > 0, `Modrinth search "chunky" for Paper ${v}: ${found.hits.slice(0, 3).map((h) => h.title).join(', ')}`);
      const hit = found.hits.find((h) => /^chunky$/i.test(h.title)) || found.hits[0];
      const done = await app.addons.install(id, hit.project, hit.title);
      const list = (await app.addons.list(id)).items;
      check(list.some((a) => a.title === hit.title && a.size > 10000), `installed from Modrinth: ${done.installed.join(', ')} (${list.map((a) => a.file).join(', ')})`);
    } catch (e) {
      fail(`Modrinth plugin: ${e.message}`);
    }
    await up(`Paper ${v}`, id);
    const out = text(id);
    check(/\[Geyser-Spigot\] Done \(/.test(out) && /19132/.test(out), `Geyser is up and names port 19132: ${(out.match(/.*Geyser-Spigot\] .*19132.*/) || out.match(/.*Geyser-Spigot\] Done.*/) || ['(no such line)'])[0].slice(0, 130)}`);
    check(/floodgate/i.test(out), 'Floodgate is loaded');
    await sleep(1500);
    const plugins = (await app.addons.list(id)).items;
    check(plugins.length >= 3 && plugins.every((a) => a.loaded === true && a.problem === null), `DynaHost sees that the server loaded every plugin: ${plugins.map((a) => `${a.title.split(' (')[0]} ${a.version} loaded=${a.loaded}`).join(', ')}`);
    say(`       ${(text(id).match(/DynaHost: the server loaded.*/) || ['(no report line)'])[0].slice(0, 200)}`);
    if (islands) check(/BSkyBlock/i.test(out), `BSkyBlock is loaded: ${(out.match(/.*BSkyBlock.*/) || [''])[0].slice(0, 120)}`);
    m.command(id, 'list');
    await until('the answer to "list"', () => /There are \d+ of a max/.test(text(id)), 20000).then(() => ok('"list" is answered'), (e) => fail(e.message));
    m.command(id, 'whitelist add Notch');
    m.command(id, 'op Notch');
    // The server looks the player up at Minecraft's own service, which can take a while.
    await until('the lists', () => app.players.view(id).admins.includes('Notch') && app.players.view(id).allowed.includes('Notch'), 60000).catch(() => {});
    const players = app.players.view(id);
    check(players.admins.includes('Notch') && players.allowed.includes('Notch'), `players: admin and guest list are read back (${JSON.stringify({ admins: players.admins, allowed: players.allowed })})`);
    const use = await m.usage(id);
    check(use.memory > 100, `memory in use is measured: ${use.memory} MB`);
    const backup = await app.backups.create(id, 'ci');
    check(backup.size > 10000 && backup.worlds.length >= 1, `backup while running: ${backup.files} files, ${Math.round(backup.size / 1024)} KB, worlds ${backup.worlds.join(', ')}`);
    await down(`Paper ${v}`, id);
    const restored = await app.backups.restore(id, backup.name);
    check(restored.files === backup.files, `the backup is put back (${restored.files} files)`);
    await up(`Paper ${v} with the backup back`, id);
    await down(`Paper ${v}`, id);
    return id;
  });

  await step('fabric', async (keep) => {
    const v = newest.fabric;
    const id = keep(await bring(`Fabric ${v}`, { name: 'Fabric test', software: 'fabric', version: v, ram: 2048, port: port++, eula: true }));
    try {
      const done = await app.addons.install(id, 'lithium', 'Lithium');
      check((await app.addons.list(id)).items.length >= 1, `a mod from Modrinth: ${done.installed.join(', ')}`);
    } catch (e) {
      say(`note Lithium for Fabric ${v}: ${e.message}`);
    }
    // A plugin put among the mods by mistake is named before the start, and found not loaded after it.
    const chunky = fs.readdirSync(path.join(home, 'downloads')).length && [...m.servers.values()].map((x) => path.join(x.dir, 'plugins')).flatMap((d) => (fs.existsSync(d) ? fs.readdirSync(d).filter((f) => /^Chunky.*\.jar$/.test(f)).map((f) => path.join(d, f)) : []))[0];
    if (chunky) fs.copyFileSync(chunky, path.join(m.get(id).dir, 'mods', path.basename(chunky)));
    await up(`Fabric ${v}`, id);
    if (chunky) {
      check(/!!\s+Chunky.*plugin for Paper.*Fabric server loads Fabric mods/.test(text(id)), `a plugin among the mods is called out: ${(text(id).match(/.*!!.*Chunky.*/) || ['(no such line)'])[0].slice(0, 150)}`);
      fs.rmSync(path.join(m.get(id).dir, 'mods', path.basename(chunky)), { force: true });
    }
    check(/fabricloader|Fabric Loader/i.test(text(id)), 'it is Fabric that runs');
    await sleep(1500);
    const mods = (await app.addons.list(id)).items;
    check(mods.some((a) => /lithium/i.test(a.title) && a.loaded === true && a.type === 'fabric'), `DynaHost sees that the server loaded the mod: ${mods.map((a) => `${a.title} ${a.version} loaded=${a.loaded}`).join(', ')}`);
    check(/DynaHost: the server loaded \d+ mods: .*Lithium/.test(text(id)), `and says so in the console: ${(text(id).match(/DynaHost: the server loaded.*/) || ['(no such line)'])[0]}`);
    await down(`Fabric ${v}`, id);
    return id;
  });

  await step('vanilla', async (keep) => {
    const id = keep(await bring(`Vanilla ${newest.vanilla}`, { name: 'Vanilla test', software: 'vanilla', version: newest.vanilla, ram: 2048, port: port++, eula: true, preset: 'flat' }));
    await up(`Vanilla ${newest.vanilla}`, id);
    await down(`Vanilla ${newest.vanilla}`, id);
    return id;
  });

  await step('purpur', async (keep) => {
    const id = keep(await bring(`Purpur ${newest.purpur}`, { name: 'Purpur test', software: 'purpur', version: newest.purpur, ram: 2048, port: port++, eula: true }));
    await up(`Purpur ${newest.purpur}`, id);
    await down(`Purpur ${newest.purpur}`, id);
    return id;
  });

  await step('neoforge', async (keep) => {
    const id = keep(await bring(`NeoForge ${newest.neoforge}`, { name: 'NeoForge test', software: 'neoforge', version: newest.neoforge, ram: 3072, port: port++, eula: true }));
    await up(`NeoForge ${newest.neoforge}`, id);
    await down(`NeoForge ${newest.neoforge}`, id);
    return id;
  });

  await step('forge', async (keep) => {
    // A stable, widely used Forge release exercises the installer without depending on a new game version.
    const id = keep(await bring('Forge 1.20.1', { name: 'Forge test', software: 'forge', version: '1.20.1', ram: 3072, port: port++, eula: true }));
    await up('Forge 1.20.1', id);
    check(fs.existsSync(path.join(m.get(id).dir, 'libraries', 'net', 'minecraftforge', 'forge')), 'Forge installed its loader libraries');
    await down('Forge 1.20.1', id);
    return id;
  });

  // Older versions need older Java: 1.20.4 runs on Java 17, 1.16.5 on Java 8. Both are fetched.
  for (const v of ['1.20.4', '1.16.5']) {
    await step(`paper-${v}`, async (keep) => {
      const id = keep(await bring(`Paper ${v}`, { name: `Old ${v}`, software: 'paper', version: v, ram: 2048, port: port++, eula: true }));
      await up(`Paper ${v}`, id);
      await down(`Paper ${v}`, id);
      return id;
    });
  }

  await step('modpack', async (keep) => {
    const plan = await app.addons.packPlan('adrenaserver');
    ok(`mod pack "${plan.title}" ${plan.packVersion}: ${plan.software} ${plan.version}`);
    const made = m.create({ name: plan.title, software: plan.software, version: plan.version, ram: 3072, port: port++, eula: true, modpack: plan });
    const id = keep(made.id);
    await until('the pack to be set up', () => ['stopped', 'broken'].includes(m.get(id).state), 15 * 60000);
    if (m.get(id).state === 'broken') throw new Error(`setting up failed: ${m.get(id).problem}`);
    const mods = (await app.addons.list(id)).items;
    check(mods.length > 3, `the pack brought ${mods.length} mods`);
    await up(`mod pack ${plan.title}`, id);
    await down(`mod pack ${plan.title}`, id);
    return id;
  });

  await step('troubles', async () => {
    // A second server on a port in use must be refused in plain words, before Java is started.
    const blocker = require('net').createServer().listen(25699, '0.0.0.0');
    await new Promise((r) => blocker.once('listening', r));
    const first = m.list()[0];
    if (!first) throw new Error('no server to try with');
    const before = m.get(first.id).meta.port;
    require('../core/props').writeProps(m.get(first.id).dir, { 'server-port': 25699 });
    await m.start(first.id).then(() => fail('a taken port was not noticed'), (e) => check(/Port 25699 is in use/.test(e.message), `a taken port is said: ${e.message.slice(0, 70)}`));
    require('../core/props').writeProps(m.get(first.id).dir, { 'server-port': before });
    await new Promise((r) => blocker.close(r));
  });

  say(failed ? `${failed} FAILED` : 'all passed');
  await app.close();
  process.exit(failed ? 1 : 0);
})().catch(async (e) => {
  fail(`the test broke off: ${e.stack || e.message}`);
  await app.close().catch(() => {});
  process.exit(1);
});
