'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { compareVersions, selectUpdate, getTaggedCommit, makeUpdateScript } = require('../electron/updater');

const digest = 'sha256:' + '1'.repeat(64);
const current = { version: '1.0.0', commit: 'a'.repeat(40), builtAt: '2026-01-01T00:00:00Z' };
const release = (assets, extra = {}) => ({
  target_commitish: 'stale-target-must-not-be-trusted',
  taggedCommit: 'b'.repeat(40),
  published_at: '2026-02-01T00:00:00Z',
  assets: [
    { name: 'DynaHost-Setup-1.0.0.exe', updated_at: '2026-02-01T00:00:00Z', digest },
    { name: 'DynaHost-Portable-1.0.0.exe', updated_at: '2026-02-01T00:00:00Z', digest },
    ...assets,
  ],
  ...extra,
});

test('a newer release offers the matching Windows installer', () => {
  const result = selectUpdate(release([{ name: 'DynaHost-Setup-1.1.0.exe', updated_at: '2026-03-01T00:00:00Z', digest }]), current, 'setup');
  assert.equal(result.updateAvailable, true);
  assert.equal(result.canInstall, true);
  assert.equal(result.latestVersion, '1.1.0');
  assert.equal(result.asset.kind, 'setup');
});

test('portable updates do not select the setup executable', () => {
  const result = selectUpdate(release([{ name: 'DynaHost-Portable-1.1.0.exe', updated_at: '2026-03-01T00:00:00Z', digest }]), current, 'portable');
  assert.equal(result.updateAvailable, true);
  assert.equal(result.asset.kind, 'portable');
  assert.match(result.asset.name, /Portable/);
});

test('a later same-version release is recognized by its build commit', () => {
  const result = selectUpdate(release([]), current, 'setup');
  assert.equal(result.updateAvailable, true);
  const same = selectUpdate(release([], { taggedCommit: current.commit }), current, 'setup');
  assert.equal(same.updateAvailable, false);
  const staleTarget = selectUpdate(release([], { target_commitish: current.commit }), current, 'setup');
  assert.equal(staleTarget.updateAvailable, true);
  const unknown = selectUpdate(release([], { taggedCommit: null }), current, 'setup');
  assert.equal(unknown.updateAvailable, false);
});

test('an older release is not offered as a downgrade', () => {
  const newer = { ...current, builtAt: '2026-04-01T00:00:00Z' };
  const result = selectUpdate(release([]), newer, 'setup');
  assert.equal(result.updateAvailable, false);
  assert.ok(compareVersions('1.0.1', '1.0.0') > 0);
  assert.ok(compareVersions('1.0.0', '1.0.0-beta') > 0);
});

test('an update without a checksum is not installed', () => {
  const result = selectUpdate(release([{ name: 'DynaHost-Setup-1.1.0.exe', updated_at: '2026-03-01T00:00:00Z', digest: null }]), current, 'setup');
  assert.equal(result.updateAvailable, true);
  assert.equal(result.canInstall, false);
  assert.match(result.message, /checksum/i);
});

test('the updater reads the commit from lightweight and annotated release tags', async () => {
  const sha = 'c'.repeat(40);
  const lightweight = await getTaggedCommit(async () => ({ object: { type: 'commit', sha } }));
  assert.equal(lightweight, sha);
  const annotated = await getTaggedCommit(async (url) => url.includes('/git/tags/')
    ? { object: { type: 'commit', sha } }
    : { object: { type: 'tag', url: 'https://api.github.com/repos/example/repo/git/tags/tag' } });
  assert.equal(annotated, sha);
});

test('the Windows helper replaces portable files and runs setup silently', () => {
  const portable = makeUpdateScript({ kind: 'portable', current: 'C:\\Games\\DynaHost\\DynaHost.exe', newFile: 'C:\\Temp\\new.exe', pid: 42 });
  assert.match(portable, /Move-Item/);
  assert.match(portable, /DynaHost\.exe/);
  const setup = makeUpdateScript({ kind: 'setup', current: 'C:\\Games\\DynaHost\\DynaHost.exe', newFile: 'C:\\Temp\\setup.exe', pid: 42 });
  assert.match(setup, /\/S/);
  assert.match(setup, /Start-Process/);
});
