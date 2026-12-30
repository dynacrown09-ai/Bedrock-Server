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

/** Read the major version from java -version output: 8, 17, 21, 25...; 0 when it is not one. */
function versionFromOutput(out) {
  const m = /\bversion\s+"(\d+)(?:\.(\d+))?/.exec(String(out || ''));
  if (!m) return 0;
  return m[1] === '1' ? Number(m[2] || 0) : Number(m[1]);
}

/** The version of a java program, or 0 when it cannot be started or identified. */
async function versionOf(exe) {
  const { error, out } = await run(exe, ['-version']);
  if (error && !out) return 0;
  return versionFromOutput(out);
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

const unique = (items) => [...new Set(items.filter(Boolean))];

/**
 * Every java executable named by PATH, not just the first one. A computer can have Java 21 and
 * Java 25 side by side; stopping at the first PATH answer would make DynaHost ignore Java 25.
 * Both a bin directory and a JDK root are accepted in PATH.
 */
function pathCandidates(env = process.env) {
  const value = env.PATH || env.Path || '';
  return String(value).split(path.delimiter).flatMap((entry) => {
    const clean = entry.trim().replace(/^"|"$/g, '');
    if (!clean) return [];
    return [path.join(clean, EXE), path.join(clean, 'bin', EXE)];
  });
}

/**
 * Java installers do not all add themselves to PATH or set JAVA_HOME. Look in the usual Windows
 * installation folders too, and collect every installation rather than returning the first one.
 */
function windowsInstallCandidates(env = process.env) {
  if (process.platform !== 'win32') return [];
  const roots = [];
  const addRoot = (base, ...parts) => {
    if (!base) return;
    const root = path.join(base, ...parts);
    if (fs.existsSync(root)) roots.push(root);
  };
  for (const key of ['PROGRAMFILES', 'PROGRAMFILES(X86)']) {
    for (const folder of ['Java', 'Eclipse Adoptium', 'OpenJDK', 'Microsoft']) addRoot(env[key], folder);
  }
  for (const folder of ['Java', 'Eclipse Adoptium', 'OpenJDK', path.join('Programs', 'Java'), path.join('Programs', 'Eclipse Adoptium'), path.join('Programs', 'OpenJDK')]) {
    addRoot(env.LOCALAPPDATA, folder);
  }

  const found = [];
  const visit = (dir, depth) => {
    if (depth > 2) return;
    for (const candidate of [path.join(dir, 'bin', EXE), path.join(dir, 'jre', 'bin', EXE)]) {
      if (fs.existsSync(candidate)) found.push(candidate);
    }
    let entries;
    try {
      entries = fs.readdirSync(dir, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      if (!entry.isDirectory()) continue;
      // These are contents of a JDK/JRE, not separate installations. Skipping them keeps the
      // scan small while still finding jdk-25/bin/java.exe below a vendor folder.
      if (['bin', 'lib', 'lib64', 'jre', 'conf', 'legal', 'man', 'include', 'src'].includes(entry.name.toLowerCase())) continue;
      visit(path.join(dir, entry.name), depth + 1);
    }
  };
  for (const root of unique(roots)) visit(root, 0);
  return unique(found);
}

/** All plausible Java programs, with the explicitly configured one first. */
function installedCandidates(env = process.env) {
  const candidates = [];
  if (env.JAVA_HOME) candidates.push(path.join(env.JAVA_HOME, 'bin', EXE), path.join(env.JAVA_HOME, EXE));
  // On Windows, name java.exe explicitly as well as the PATH command java.
  candidates.push(EXE);
  if (process.platform === 'win32') candidates.push('java');
  candidates.push(...pathCandidates(env), ...windowsInstallCandidates(env));
  return unique(candidates);
}

/** Return the first candidate that actually reports the requested major version. */
async function findInstalled(feature, candidates, probe = versionOf) {
  for (const candidate of unique(candidates)) {
    let version = 0;
    try {
      version = await probe(candidate);
    } catch {
      // A bad candidate must not prevent trying the other installed Java programs.
    }
    if (version === feature) return candidate;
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
  ensure(feature, onProgress, onRetry) {
    if (this.forced) return Promise.resolve(this.forced);
    if (this.found.has(feature)) return Promise.resolve(this.found.get(feature));
    if (!this.busy.has(feature)) {
      this.busy.set(
        feature,
        this.locate(feature, onProgress, onRetry).finally(() => this.busy.delete(feature)),
      );
    }
    return this.busy.get(feature);
  }

  async locate(feature, onProgress, onRetry) {
    const own = findIn(path.join(this.dir, String(feature)));
    if (own && (await versionOf(own)) === feature) {
      this.found.set(feature, own);
      return own;
    }
    // One that is on the computer already, if it is exactly the version needed. Check all
    // candidates: the first java on PATH may be an older version than the one installed for us.
    const found = await findInstalled(feature, installedCandidates());
    if (found) {
      this.found.set(feature, found);
      return found;
    }
    const exe = await this.fetch(feature, onProgress, onRetry);
    this.found.set(feature, exe);
    return exe;
  }

  async fetch(feature, onProgress, onRetry) {
    const os = process.platform === 'win32' ? 'windows' : process.platform === 'darwin' ? 'mac' : 'linux';
    const arch = process.arch === 'arm64' ? 'aarch64' : 'x64';
    const zip = os === 'windows';
    const url = `https://api.adoptium.net/v3/binary/latest/${feature}/ga/${os}/${arch}/jre/hotspot/normal/eclipse`;
    const target = path.join(this.dir, String(feature));
    const archive = path.join(this.dir, `java-${feature}.${zip ? 'zip' : 'tar.gz'}`);
    await fs.promises.rm(target, { recursive: true, force: true });
    await fs.promises.mkdir(target, { recursive: true });
    await download(url, archive, { onProgress, onRetry });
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

module.exports = { Java, versionOf, versionFromOutput, pathCandidates, installedCandidates, findInstalled };
