'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { Manager } = require('../core/servers');
const { Addons } = require('../core/addons');
const { PROVIDERS, forgeVersions, forgeBuild, forgeInstallerUrl } = require('../core/software');
const { fitFor } = require('../core/jarinfo');

function temporaryHome(t) {
  const home = fs.mkdtempSync(path.join(os.tmpdir(), 'dynahost-forge-'));
  t.after(() => fs.rmSync(home, { recursive: true, force: true }));
  return home;
}

function loaderServer(t, software = 'forge') {
  const home = temporaryHome(t);
  const manager = new Manager({ home, demo: false });
  manager.progress = () => {};
  manager.downloadRetry = () => () => {};
  manager.java.ensure = async () => 'java';
  const dir = path.join(home, 'servers', software);
  fs.mkdirSync(dir, { recursive: true });
  const server = {
    meta: { id: software, name: software, software, version: '1.20.1', build: '1.20.1-47.4.30', ram: 2048, jar: 'server.jar', installed: true },
    dir, state: 'stopped', lines: [], seq: 0, players: new Set(), proc: null,
  };
  manager.servers.set(software, server);
  return { manager, server };
}

test('Forge uses the official recommended build and falls back to latest', () => {
  const data = { promos: {
    '1.20.1-latest': '47.4.32',
    '1.20.1-recommended': '47.4.30',
    '1.21.1-latest': '52.1.24',
    '1.20.1-other': 'not-a-build',
  } };
  assert.deepEqual(forgeVersions(data), ['1.21.1', '1.20.1']);
  assert.deepEqual(forgeBuild(data, '1.20.1'), { build: '1.20.1-47.4.30', channel: 'recommended' });
  assert.deepEqual(forgeBuild(data, '1.21.1'), { build: '1.21.1-52.1.24', channel: 'latest' });
  assert.equal(forgeBuild(data, '1.20.2'), null);
  assert.equal(forgeInstallerUrl('1.20.1-47.4.30'), 'https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.4.30/forge-1.20.1-47.4.30-installer.jar');
  assert.equal(PROVIDERS.forge.name, 'Forge');
  assert.deepEqual(PROVIDERS.forge.loaders, ['forge']);
});

test('Forge mods are distinguished from Fabric mods', () => {
  assert.equal(fitFor({ kind: 'forge' }, 'forge', 'Forge'), null);
  assert.match(fitFor({ kind: 'fabric' }, 'forge', 'Forge'), /Forge mods/);
  assert.match(fitFor({ kind: 'forge' }, 'fabric', 'Fabric'), /Fabric mods/);
});

test('modern Forge starts from its installer argument file', async (t) => {
  const { manager, server } = loaderServer(t);
  const args = manager.loaderArgsFile(server);
  fs.mkdirSync(path.dirname(args.full), { recursive: true });
  fs.writeFileSync(args.full, '');
  const command = await manager.commandLine(server);
  assert.ok(command.args.includes(`@${args.file}`));
  assert.ok(command.args.includes('nogui'));
  assert.ok(!command.args.includes('-jar'));
});

test('older Forge can start its generated forge jar', async (t) => {
  const { manager, server } = loaderServer(t);
  server.meta.version = '1.16.5';
  server.meta.build = '1.16.5-36.2.34';
  server.meta.jar = 'forge-1.16.5-36.2.34.jar';
  fs.writeFileSync(path.join(server.dir, server.meta.jar), 'forge');
  const command = await manager.commandLine(server);
  assert.ok(command.args.includes('-jar'));
  assert.ok(command.args.includes(server.meta.jar));
  assert.ok(!command.args.some((arg) => String(arg).startsWith('@libraries/')));
});

test('Fabric setup installs both foundation mods once, but Forge does not', async (t) => {
  const home = temporaryHome(t);
  const manager = new Manager({ home, demo: true });
  const addons = new Addons(manager);
  const fabric = manager.create({ name: 'Fabric mods', software: 'fabric', version: '1.21.4', ram: 1024, port: 25601, eula: true });
  await manager.get(fabric.id).installing;
  const fabricDir = manager.get(fabric.id).dir;
  for (const file of ['fabric-api-1.0.0.jar', 'fabric-language-kotlin-1.0.0.jar']) assert.ok(fs.existsSync(path.join(fabricDir, 'mods', file)), file);
  const before = fs.readdirSync(path.join(fabricDir, 'mods')).sort();
  await addons.ensureFabricDependencies(manager.get(fabric.id), { force: true });
  assert.deepEqual(fs.readdirSync(path.join(fabricDir, 'mods')).sort(), before);

  const forge = manager.create({ name: 'Forge mods', software: 'forge', version: '1.20.1', ram: 1024, port: 25602, eula: true });
  await manager.get(forge.id).installing;
  assert.equal(manager.get(forge.id).state, 'stopped');
  assert.equal(fs.existsSync(path.join(manager.get(forge.id).dir, 'mods')), false);
});
