'use strict';
// Java discovery must not confuse an installed Java 25 with the first Java on PATH.
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('path');
const { versionFromOutput, pathCandidates, findInstalled } = require('../core/java');

const exe = process.platform === 'win32' ? 'java.exe' : 'java';

test('reads Java 8 and modern Java version output', () => {
  assert.equal(versionFromOutput('java version "1.8.0_461"\nJava(TM) SE Runtime Environment'), 8);
  assert.equal(versionFromOutput('openjdk version "21.0.7" 2025-04-15'), 21);
  assert.equal(versionFromOutput('openjdk version "25.0.1" 2025-10-21'), 25);
  assert.equal(versionFromOutput('openjdk version "25-ea" 2025-09-16'), 25);
  assert.equal(versionFromOutput('not a java program'), 0);
});

test('checks later PATH candidates when the first Java is a different version', async () => {
  const candidates = ['java-21', 'java-25'];
  const checked = [];
  const found = await findInstalled(25, candidates, async (candidate) => {
    checked.push(candidate);
    return candidate === 'java-25' ? 25 : 21;
  });
  assert.equal(found, 'java-25');
  assert.deepEqual(checked, candidates);
});

test('a different Java version is not used as a substitute', async () => {
  const found = await findInstalled(25, ['java-21'], async () => 21);
  assert.equal(found, null);
});

test('PATH discovery includes every Java bin directory', () => {
  const first = path.join('tmp', 'java-21', 'bin');
  const second = path.join('tmp', 'java-25', 'bin');
  const candidates = pathCandidates({ PATH: [first, second].join(path.delimiter) });
  assert.ok(candidates.includes(path.join(first, exe)));
  assert.ok(candidates.includes(path.join(second, exe)));
});
