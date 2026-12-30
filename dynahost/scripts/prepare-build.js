'use strict';
// Record the source identity inside the packaged app. The updater uses this to recognize
// same-version fixes as well as ordinary version-number increases.
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const root = path.join(__dirname, '..');
const pkg = require('../package.json');
let commit = process.env.GITHUB_SHA || process.env.DYNAHOST_BUILD_COMMIT || '';
if (!commit) {
  try {
    commit = execFileSync('git', ['rev-parse', 'HEAD'], { cwd: root, encoding: 'utf8' }).trim();
  } catch {
    // A source archive without .git can still be built; the version remains available.
  }
}
const info = { version: pkg.version, commit: commit || 'unknown', builtAt: new Date().toISOString() };
fs.writeFileSync(path.join(root, 'build-info.json'), JSON.stringify(info, null, 2) + '\n');
console.log(`DynaHost build ${info.version} (${info.commit})`);
