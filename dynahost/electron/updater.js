'use strict';
// DynaHost's application updater. It uses the ordinary GitHub release assets, so an update does
// not need a second download service or a new installer format. The release API supplies a
// SHA-256 digest for each asset; the downloaded file is checked before Windows is asked to run it.
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawn } = require('child_process');
const { getJson, download } = require('../core/net');
const pkg = require('../package.json');

const RELEASE_API = 'https://api.github.com/repos/dynacrown09-ai/Bedrock-Server/releases/tags/dynahost';
const RELEASE_REF_API = 'https://api.github.com/repos/dynacrown09-ai/Bedrock-Server/git/ref/tags/dynahost';
const RELEASE_URL = 'https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynahost';
const ASSET_NAME = /^DynaHost-(Setup|Portable)-(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)\.exe$/;

function readBuildInfo() {
  const fallback = { version: pkg.version, commit: 'unknown', builtAt: null };
  try {
    const saved = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'build-info.json'), 'utf8'));
    return {
      version: String(saved.version || fallback.version),
      commit: String(saved.commit || fallback.commit),
      builtAt: saved.builtAt || null,
    };
  } catch {
    return fallback;
  }
}

function versionParts(value) {
  const m = /^(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?/.exec(String(value || ''));
  return m ? { numbers: m.slice(1, 4).map(Number), pre: m[4] || '' } : null;
}

/** Compare ordinary release versions, including a prerelease before its final release. */
function compareVersions(a, b) {
  const pa = versionParts(a);
  const pb = versionParts(b);
  if (!pa || !pb) return String(a).localeCompare(String(b), undefined, { numeric: true });
  for (let i = 0; i < 3; i++) if (pa.numbers[i] !== pb.numbers[i]) return pa.numbers[i] - pb.numbers[i];
  if (!!pa.pre !== !!pb.pre) return pa.pre ? -1 : 1;
  return pa.pre.localeCompare(pb.pre, undefined, { numeric: true });
}

function commit(value) {
  return typeof value === 'string' && /^[0-9a-f]{7,40}$/i.test(value) ? value.toLowerCase() : null;
}

function sameCommit(a, b) {
  return !!a && !!b && (a === b || a.startsWith(b) || b.startsWith(a));
}

function sha256Of(asset) {
  const digest = String(asset && asset.digest || '');
  const m = /^sha256:([a-f0-9]{64})$/i.exec(digest);
  if (m) return m[1].toLowerCase();
  const direct = String(asset && asset.sha256 || '');
  return /^[a-f0-9]{64}$/i.test(direct) ? direct.toLowerCase() : null;
}

/** Choose the appropriate installer and decide whether the release is newer than this build. */
function selectUpdate(release, current, kind) {
  const wanted = kind === 'portable' ? 'Portable' : 'Setup';
  const assets = (release.assets || []).map((asset) => {
    const m = ASSET_NAME.exec(asset.name || '');
    return m && m[1] === wanted ? { ...asset, version: m[2], kind: m[1].toLowerCase() } : null;
  }).filter(Boolean).sort((a, b) => compareVersions(b.version, a.version) || Date.parse(b.updated_at || 0) - Date.parse(a.updated_at || 0));
  const asset = assets[0] || null;
  const currentVersion = current.version || pkg.version;
  let updateAvailable = false;
  if (asset) {
    const comparison = compareVersions(asset.version, currentVersion);
    if (comparison > 0) updateAvailable = true;
    if (comparison === 0) {
      // CI keeps the version at 1.0.0 for fixes. A build records its commit and time, so a
      // same-version release made later is still recognized without offering an older release.
      const mine = commit(current.commit);
      const theirs = commit(release.taggedCommit);
      const different = mine && theirs ? !sameCommit(mine, theirs) : false;
      const released = Date.parse(asset.updated_at || release.published_at || '');
      const built = Date.parse(current.builtAt || '');
      updateAvailable = !!different && Number.isFinite(released) && (!Number.isFinite(built) || released > built);
    }
  }
  const sha256 = asset ? sha256Of(asset) : null;
  let message = `DynaHost is up to date (${currentVersion}).`;
  if (!asset) message = `No ${wanted.toLowerCase()} update was found in the DynaHost release.`;
  else if (updateAvailable && !sha256) message = `DynaHost ${asset.version} is available, but its download has no SHA-256 checksum.`;
  else if (updateAvailable) message = `DynaHost ${asset.version} is available.`;
  return {
    asset,
    updateAvailable,
    currentVersion,
    latestVersion: asset ? asset.version : null,
    canInstall: !!asset && updateAvailable && !!sha256,
    message,
  };
}

/** The release target can be an old branch name; the tag is the build that was actually uploaded. */
async function getTaggedCommit(fetchJson = getJson) {
  let object = (await fetchJson(RELEASE_REF_API)).object;
  for (let depth = 0; object && depth < 4; depth++) {
    if (object.type === 'commit') return commit(object.sha);
    if (object.type !== 'tag' || !object.url) return null;
    object = (await fetchJson(object.url)).object;
  }
  return null;
}

const psQuote = (value) => `'${String(value).replace(/'/g, "''")}'`;

/** A small detached Windows helper runs after DynaHost has exited and released its executable. */
function makeUpdateScript({ kind, current, newFile, pid }) {
  const wait = `$ErrorActionPreference = 'Stop'\n$dynahostPid = ${Math.max(0, Number(pid) || 0)}\nfor ($i = 0; $i -lt 120; $i++) {\n  if (-not (Get-Process -Id $dynahostPid -ErrorAction SilentlyContinue)) { break }\n  Start-Sleep -Milliseconds 500\n}\nif (Get-Process -Id $dynahostPid -ErrorAction SilentlyContinue) { throw 'DynaHost did not close in time.' }\n`;
  if (kind === 'portable') {
    return wait + `$current = ${psQuote(current)}\n$newFile = ${psQuote(newFile)}\n$backup = $current + '.before-update'\n$moved = $false\nfor ($i = 0; $i -lt 20; $i++) {\n  try { Move-Item -LiteralPath $current -Destination $backup -Force; $moved = $true; break } catch { Start-Sleep -Milliseconds 500 }\n}\nif (-not $moved) { throw 'Could not replace the portable DynaHost executable.' }\ntry {\n  Copy-Item -LiteralPath $newFile -Destination $current -Force\n  Start-Process -FilePath $current\n  Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue\n  Remove-Item -LiteralPath $newFile -Force -ErrorAction SilentlyContinue\n} catch {\n  if (Test-Path -LiteralPath $current) { Remove-Item -LiteralPath $current -Force -ErrorAction SilentlyContinue }\n  if (Test-Path -LiteralPath $backup) { Move-Item -LiteralPath $backup -Destination $current -Force }\n  throw\n}\n`;
  }
  return wait + `$setup = Start-Process -FilePath ${psQuote(newFile)} -ArgumentList '/S' -Wait -PassThru\nif ($setup.ExitCode -ne 0) {\n  Start-Process -FilePath ${psQuote(current)}\n  Remove-Item -LiteralPath ${psQuote(newFile)} -Force -ErrorAction SilentlyContinue\n  throw "DynaHost setup returned exit code $($setup.ExitCode)."\n}\nStart-Process -FilePath ${psQuote(current)}\nRemove-Item -LiteralPath ${psQuote(newFile)} -Force -ErrorAction SilentlyContinue\n`;
}

class AppUpdater {
  constructor({ app, onStatus = () => {}, beforeInstall = async () => {}, quit, platform = process.platform, env = process.env, execPath = process.execPath, pid = process.pid } = {}) {
    this.app = app;
    this.onStatus = onStatus;
    this.beforeInstall = beforeInstall;
    this.quit = quit || (() => this.app && this.app.quit());
    this.platform = platform;
    this.env = env;
    this.execPath = execPath;
    this.pid = pid;
    this.busy = false;
    this.selection = null;
    this.current = null;
    this.kindName = null;
  }

  emit(status) {
    try { this.onStatus(status); } catch { /* A closed window must not stop an update. */ }
  }

  portableFile() {
    if (this.env.PORTABLE_EXECUTABLE_FILE) return path.resolve(this.env.PORTABLE_EXECUTABLE_FILE);
    if (this.env.PORTABLE_EXECUTABLE_DIR && this.env.PORTABLE_EXECUTABLE_APP_FILENAME) return path.join(this.env.PORTABLE_EXECUTABLE_DIR, this.env.PORTABLE_EXECUTABLE_APP_FILENAME);
    return null;
  }

  kind() {
    return this.portableFile() ? 'portable' : 'setup';
  }

  publicResult() {
    const s = this.selection;
    const packaged = !!(this.app && this.app.isPackaged);
    return {
      currentVersion: this.current ? this.current.version : pkg.version,
      latestVersion: s ? s.latestVersion : null,
      updateAvailable: !!(s && s.updateAvailable),
      canInstall: !!(s && s.canInstall && packaged && this.platform === 'win32'),
      kind: this.kindName,
      releaseUrl: RELEASE_URL,
      message: this.platform !== 'win32' ? 'Application updates are available in the Windows desktop app.' : !packaged ? 'Application updates can be installed in the packaged Windows app.' : s ? s.message : 'Check for a DynaHost update.',
    };
  }

  async check() {
    if (this.platform !== 'win32') {
      this.selection = null;
      this.current = readBuildInfo();
      this.kindName = this.kind();
      const result = this.publicResult();
      this.emit({ state: 'ready', ...result });
      return result;
    }
    this.current = readBuildInfo();
    this.kindName = this.kind();
    let release;
    try {
      release = await getJson(RELEASE_API);
    } catch (e) {
      throw new Error(`Could not check for DynaHost updates: ${e.message}`);
    }
    let taggedCommit = null;
    try {
      taggedCommit = await getTaggedCommit();
    } catch {
      // A newer version number needs no tag lookup. For a same-version build, withholding the
      // update is safer than trusting the release's potentially stale target_commitish field.
    }
    this.selection = selectUpdate({ ...release, taggedCommit }, this.current, this.kindName);
    const result = this.publicResult();
    this.emit({ state: 'ready', ...result });
    return result;
  }

  async install() {
    if (this.busy) throw new Error('An application update is already in progress.');
    if (this.platform !== 'win32') throw new Error('Application updates are only available on Windows.');
    if (!this.app || !this.app.isPackaged) throw new Error('Application updates can only be installed in the packaged Windows app.');
    this.busy = true;
    let temporary = null;
    try {
      if (!this.selection) await this.check();
      if (!this.selection || !this.selection.updateAvailable) {
        this.busy = false;
        return { started: false, message: this.selection ? this.selection.message : 'DynaHost is already up to date.' };
      }
      if (!this.selection.canInstall) throw new Error(this.selection.message);
      await this.beforeInstall();
      const asset = this.selection.asset;
      const sha256 = sha256Of(asset);
      if (!sha256) throw new Error('The update has no SHA-256 checksum, so it was not downloaded.');
      const kind = this.kindName;
      const current = kind === 'portable' ? this.portableFile() : path.resolve(this.execPath);
      if (!current) throw new Error('DynaHost could not find its portable executable. Download the update from the release page instead.');
      temporary = await fs.promises.mkdtemp(path.join(os.tmpdir(), 'dynahost-update-'));
      const newFile = path.join(temporary, asset.name);
      this.emit({ state: 'downloading', version: asset.version, done: 0, total: 0 });
      await download(asset.browser_download_url, newFile, {
        check: { sha256 },
        onProgress: (done, total) => this.emit({ state: 'downloading', version: asset.version, done, total }),
        onRetry: (message) => this.emit({ state: 'downloading', version: asset.version, message }),
      });
      // A server may have been started while the update was downloading. Do not interrupt it.
      await this.beforeInstall();
      const script = path.join(temporary, 'apply-update.ps1');
      await fs.promises.writeFile(script, makeUpdateScript({ kind, current, newFile, pid: this.pid }));
      const child = spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', script], { detached: true, stdio: 'ignore', windowsHide: true });
      child.on('error', (e) => this.emit({ state: 'error', message: e.message }));
      await new Promise((resolve, reject) => {
        child.once('spawn', resolve);
        child.once('error', reject);
      });
      child.unref();
      this.emit({ state: 'restarting', version: asset.version });
      setTimeout(() => this.quit(), 250);
      return { started: true, version: asset.version, kind, message: 'Update downloaded. DynaHost will restart to finish installing it.' };
    } catch (e) {
      this.busy = false;
      if (temporary) await fs.promises.rm(temporary, { recursive: true, force: true }).catch(() => {});
      this.emit({ state: 'error', message: e.message });
      throw e;
    }
  }
}

module.exports = { AppUpdater, RELEASE_API, RELEASE_REF_API, RELEASE_URL, readBuildInfo, compareVersions, selectUpdate, getTaggedCommit, makeUpdateScript };
