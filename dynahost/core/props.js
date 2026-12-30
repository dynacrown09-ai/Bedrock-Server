'use strict';
// server.properties: read and changed line by line, so that whatever else stands in it stays as it was.
const fs = require('fs');
const path = require('path');

function readProps(dir) {
  const out = {};
  let text = '';
  try {
    text = fs.readFileSync(path.join(dir, 'server.properties'), 'utf8');
  } catch {
    return out;
  }
  for (const line of text.split(/\r?\n/)) {
    if (!line || line.startsWith('#') || line.startsWith('!')) continue;
    const i = line.indexOf('=');
    if (i > 0) out[line.slice(0, i).trim()] = line.slice(i + 1).replace(/\\:/g, ':');
  }
  return out;
}

function writeProps(dir, changes) {
  const file = path.join(dir, 'server.properties');
  let lines = [];
  try {
    lines = fs.readFileSync(file, 'utf8').split(/\r?\n/);
  } catch {
    lines = ['#Minecraft server properties'];
  }
  const left = new Map(Object.entries(changes).map(([k, v]) => [k, String(v)]));
  const written = new Set();
  lines = lines
    .map((line) => {
      const i = line.indexOf('=');
      if (i <= 0 || line.startsWith('#')) return line;
      const key = line.slice(0, i).trim();
      // A setting that stands in the file twice is written once: the server would read the last one.
      if (written.has(key)) return null;
      if (!left.has(key)) return line;
      const value = left.get(key);
      left.delete(key);
      written.add(key);
      return `${key}=${value}`;
    })
    .filter((line) => line !== null);
  while (lines.length && lines[lines.length - 1] === '') lines.pop();
  for (const [k, v] of left) lines.push(`${k}=${v}`);
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(file, lines.join('\n') + '\n');
}

module.exports = { readProps, writeProps };
