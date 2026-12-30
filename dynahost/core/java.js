'use strict';
// Java, which every Minecraft server runs on. DynaHost looks for the right one on the computer and,
// when there is none, fetches it once (Eclipse Temurin, the free build of Java) into its own folder.
const fs = require('fs');
const path = require('path');
const { execFile } = require('child_process');
const { download } = require('./net');
const { unzip } = require('./zip');

const EXE = process.platform === 'win32' ? 'java.exe' : 'java';

function run(cmd, args, options = {}) {
  return new Promise((resolve) => {
    execFile(cmd, args, { windowsHide: true, timeout: 20000, ...options }, (error, stdout, stderr) => resolve({ error, out: String(stdout) + String(stderr) }));
  });
}

/** The version of a java program: 8, 17, 21, 25...; 0 when it is not one. */
async function versionOf(exe) {
  const { error, out } = await run(exe, ['-version']);
  if (error && !out) return 0;
  const m = /version "(\d+)(?:\.(\d+))?/.exec(out);
  if (!m) return 0;
  return m[1] === '1' ? Number(m[2]) : Number(m[1]);
}

/** Looks under a folder for bin/java, however deep the archive put it. */
function findIn(dir, depth = 0) {
  if (depth > 4 || !fs.existsSync(dir)) return null;
  const direct = path.join(dir, 'bin', EXE);
  if (fs.existsSync(direct)) return direct;
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    if (!e.isDirectory()) continue;
    const found = findIn(path.join(dir, e.name), depth + 1);
    if (found) return found;
  }
  return null;
}

class Java {
  constructor({ home, forced }) {
    this.dir = path.join(home, 'java');
    this.forced = forced || process.env.DYNAHOST_JAVA || null;
    this.found = new Map();
    this.busy = new Map();
  }

  /**
   * The java program of that version, fetched when it is not there. One fetch at a time for each
   * version, however many servers ask.
   */
  ensure(feature, onProgress) {
    if (this.forced) return Promise.resolve(this.forced);
    if (this.found.has(feature)) return Promise.resolve(this.found.get(feature));
    if (!this.busy.has(feature)) {
      this.busy.set(
        feature,
        this.locate(feature, onProgress).finally(() => this.busy.delete(feature)),
      );
    }
    return this.busy.get(feature);
  }

  async locate(feature, onProgress) {
    const own = findIn(path.join(this.dir, String(feature)));
    if (own && (await versionOf(own)) === feature) {
      this.found.set(feature, own);
      return own;
    }
    // One that is on the computer already, if it is exactly the version needed.
    const candidates = ['java'];
    if (process.env.JAVA_HOME) candidates.unshift(path.join(process.env.JAVA_HOME, 'bin', EXE));
    for (const c of candidates) {
      if ((await versionOf(c)) === feature) {
        this.found.set(feature, c);
        return c;
      }
    }
    const exe = await this.fetch(feature, onProgress);
    this.found.set(feature, exe);
    return exe;
  }

  async fetch(feature, onProgress) {
    const os = process.platform === 'win32' ? 'windows' : process.platform === 'darwin' ? 'mac' : 'linux';
    const arch = process.arch === 'arm64' ? 'aarch64' : 'x64';
    const zip = os === 'windows';
    const url = `https://api.adoptium.net/v3/binary/latest/${feature}/ga/${os}/${arch}/jre/hotspot/normal/eclipse`;
    const target = path.join(this.dir, String(feature));
    const archive = path.join(this.dir, `java-${feature}.${zip ? 'zip' : 'tar.gz'}`);
    await fs.promises.rm(target, { recursive: true, force: true });
    await fs.promises.mkdir(target, { recursive: true });
    await download(url, archive, { onProgress });
    if (zip) {
      await unzip(archive, target);
    } else {
      const { error, out } = await run('tar', ['-xzf', archive, '-C', target], { timeout: 180000 });
      if (error) throw new Error(`Java ${feature} could not be unpacked: ${out || error.message}`);
    }
    await fs.promises.rm(archive, { force: true });
    const exe = findIn(target);
    if (!exe) throw new Error(`Java ${feature} was downloaded, but there is no java program in it.`);
    if ((await versionOf(exe)) !== feature) throw new Error(`Java ${feature} was downloaded, but it does not start on this computer.`);
    return exe;
  }
}

module.exports = { Java, versionOf };
