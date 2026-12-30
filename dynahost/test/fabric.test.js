'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { Manager, diagnose } = require('../core/servers');

function setup(t) {
  const home = fs.mkdtempSync(path.join(os.tmpdir(), 'dynahost-fabric-'));
  t.after(() => fs.rmSync(home, { recursive: true, force: true }));
  const manager = new Manager({ home, demo: false });
  const dir = path.join(home, 'servers', 'fabric-test');
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, 'server.jar'), 'fabric launcher');
  const server = {
    meta: { id: 'fabric-test', name: 'Fabric', software: 'fabric', version: '1.21.4', ram: 2048, jar: 'server.jar', installed: true },
    dir,
    state: 'stopped',
    lines: [],
    seq: 0,
    players: new Set(),
  };
  manager.progress = () => {};
  manager.downloadRetry = () => () => {};
  manager.java.ensure = async () => 'java';
  return { manager, server };
}

test('Fabric gets the vanilla jar through DynaHost instead of asking Mojang directly', async (t) => {
  const { manager, server } = setup(t);
  const calls = [];
  manager.software.fetch = async (id, version, dest) => {
    calls.push({ id, version, dest });
    fs.mkdirSync(path.dirname(dest), { recursive: true });
    fs.writeFileSync(dest, 'vanilla server');
    return { build: 'test' };
  };

  const command = await manager.commandLine(server);
  const vanilla = path.join(server.dir, '.fabric', 'server', '1.21.4-server.jar');
  assert.deepEqual(calls, [{ id: 'vanilla', version: '1.21.4', dest: vanilla }]);
  assert.ok(command.args.includes('-Djava.net.useSystemProxies=true'));
  assert.ok(command.args.includes(`-Dfabric.installer.server.gameJar=${vanilla}`));
  assert.ok(command.args.indexOf(`-Dfabric.installer.server.gameJar=${vanilla}`) < command.args.indexOf('-jar'));
});

test('an existing Fabric vanilla jar is reused without another download', async (t) => {
  const { manager, server } = setup(t);
  const vanilla = path.join(server.dir, '.fabric', 'server', '1.21.4-server.jar');
  fs.mkdirSync(path.dirname(vanilla), { recursive: true });
  fs.writeFileSync(vanilla, 'already here');
  manager.software.fetch = async () => { throw new Error('must not download again'); };

  const command = await manager.commandLine(server);
  assert.ok(command.args.includes(`-Dfabric.installer.server.gameJar=${vanilla}`));
});

test('the console explains a Fabric-to-Mojang connection timeout', () => {
  const lines = [{ text: 'Request to https://launchermeta.mojang.com/mc/game/version_manifest_v2.json using DIRECT failed: Connect timed out' }];
  assert.match(diagnose(lines, 1), /VPN|proxy|firewall/i);
});
