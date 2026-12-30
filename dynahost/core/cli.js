#!/usr/bin/env node
'use strict';
// DynaHost without its window: the same program, opened in a web browser. Used for the preview
// (--demo: a stand-in instead of real servers) and for running it on a computer with no screen.
const os = require('os');
const path = require('path');
const { App } = require('./api');

const args = process.argv.slice(2);
const flag = (name, fallback) => {
  const i = args.indexOf(`--${name}`);
  return i < 0 ? fallback : args[i + 1];
};
const demo = args.includes('--demo');
const home = flag('home', demo ? path.join(os.tmpdir(), 'dynahost-preview') : path.join(os.homedir(), '.dynahost'));
const host = flag('host', '127.0.0.1');
if (!demo && host !== '127.0.0.1' && host !== 'localhost') {
  console.error('Only the preview (--demo) may be opened from other computers: the real thing answers this computer alone.');
  process.exit(2);
}
const app = new App({ home, demo, host, port: Number(flag('port', 0)), javaPath: flag('java', null) });
app.listen().then(() => {
  // The preview opens with one server to look at.
  if (demo && !app.manager.list().length) {
    try {
      app.manager.create({ name: 'Dyna Realm', software: 'paper', version: '26.4.1', ram: 2048, port: 25565, eula: true, preset: 'survival', bedrock: true });
    } catch (e) {
      console.error(e.message);
    }
  }
  console.log(`DynaHost${demo ? ' (preview: stand-in servers only)' : ''} is open at ${app.url().replace('127.0.0.1', host === '0.0.0.0' ? 'localhost' : host)}`);
  console.log(`It keeps its servers in ${home}`);
});
let closing = false;
for (const sig of ['SIGINT', 'SIGTERM']) {
  process.on(sig, async () => {
    if (closing) return;
    closing = true;
    console.log('Stopping the servers...');
    await app.close();
    process.exit(0);
  });
}
