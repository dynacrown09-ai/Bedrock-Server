'use strict';
// Who may do what: admins, the guest list, bans. Read from the files the server keeps; changed by
// the server's own commands, so that it is the server that looks up each player.
const fs = require('fs');
const path = require('path');
const { readProps } = require('./props');

function readList(dir, file) {
  try {
    const data = JSON.parse(fs.readFileSync(path.join(dir, file), 'utf8'));
    return Array.isArray(data) ? data : [];
  } catch {
    return [];
  }
}

const NAME = /^[.*]?[A-Za-z0-9_]{1,24}$/;
const COMMANDS = {
  kick: (n, why) => `kick ${n}${why ? ' ' + why : ''}`,
  ban: (n, why) => `ban ${n}${why ? ' ' + why : ''}`,
  pardon: (n) => `pardon ${n}`,
  op: (n) => `op ${n}`,
  deop: (n) => `deop ${n}`,
  allow: (n) => `whitelist add ${n}`,
  disallow: (n) => `whitelist remove ${n}`,
};

class Players {
  constructor(manager) {
    this.m = manager;
  }

  view(id) {
    const s = this.m.get(id);
    const names = (file) => readList(s.dir, file).map((e) => e.name).filter(Boolean).sort((a, b) => a.localeCompare(b));
    const online = [...s.players].sort();
    const seen = names('usercache.json').filter((n) => !online.includes(n));
    return {
      running: s.state === 'running',
      online,
      seen,
      admins: names('ops.json'),
      allowed: names('whitelist.json'),
      banned: names('banned-players.json'),
      whitelist: (readProps(s.dir)['white-list'] ?? 'false') === 'true',
    };
  }

  act(id, action, name, reason) {
    const s = this.m.get(id);
    const make = COMMANDS[action];
    if (!make) throw new Error('There is no such action.');
    const who = String(name || '').trim();
    if (!NAME.test(who)) throw new Error('That is not a player name (letters, numbers and _ only).');
    if (s.state !== 'running') throw new Error('Start the server first: it is the server that looks the player up.');
    const why = String(reason || '').replace(/[\r\n]+/g, ' ').trim().slice(0, 100);
    this.m.command(id, make(who, why));
  }
}

module.exports = { Players };
