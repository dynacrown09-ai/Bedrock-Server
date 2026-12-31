'use strict';
// The screen of DynaHost. It only shows and asks: everything is done by the program behind it (core/).
// Nothing that comes from a server, a player or a file is ever put on the page as HTML.

const $ = (id) => document.getElementById(id);
/** Makes an element. h('button', {class:'btn', onclick: f}, 'text', child...) */
function h(tag, attrs, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'class') el.className = v;
    else if (k === 'value') el.value = v;
    else if (k === 'checked' || k === 'disabled' || k === 'hidden' || k === 'selected') el[k] = !!v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat(Infinity)) if (kid != null && kid !== false) el.append(kid);
  return el;
}
/** Puts these, and only these, into an element. Lists are spread out; nothing (null, false) is left out. */
function put(el, ...kids) {
  el.replaceChildren(...kids.flat(Infinity).filter((kid) => kid != null && kid !== false));
}

const S = { info: null, servers: new Map(), id: null, tab: 'console', path: '', editing: null, history: [], historyAt: 0 };
const inApp = !!window.dynahost;
const THEME_KEY = 'dynahost.theme';
const themeMedia = window.matchMedia ? window.matchMedia('(prefers-color-scheme: light)') : null;
let themePreference = 'dark';
try {
  const saved = window.localStorage.getItem(THEME_KEY);
  if (['dark', 'light', 'system'].includes(saved)) themePreference = saved;
} catch { /* Storage can be unavailable in a private window. */ }

function applyTheme() {
  const resolved = themePreference === 'system' ? (themeMedia && themeMedia.matches ? 'light' : 'dark') : themePreference;
  document.documentElement.dataset.theme = resolved;
  document.documentElement.style.colorScheme = resolved;
  document.querySelectorAll('select[data-theme-choice]').forEach((el) => { el.value = themePreference; });
}
function setTheme(value) {
  if (!['dark', 'light', 'system'].includes(value)) return;
  themePreference = value;
  try { window.localStorage.setItem(THEME_KEY, value); } catch { /* The theme still works for this visit. */ }
  applyTheme();
}
function initTheme() {
  applyTheme();
  const changed = () => { if (themePreference === 'system') applyTheme(); };
  if (themeMedia && themeMedia.addEventListener) themeMedia.addEventListener('change', changed);
  else if (themeMedia && themeMedia.addListener) themeMedia.addListener(changed);
}
initTheme();

const STATES = { stopped: 'Stopped', starting: 'Starting', running: 'Running', stopping: 'Stopping', crashed: 'Stopped by a problem', installing: 'Setting up', broken: 'Not set up' };

async function api(method, url, body, raw) {
  let res;
  try {
    res = await fetch('api/' + url, { method, headers: raw || !body ? {} : { 'Content-Type': 'application/json' }, body: raw || (body ? JSON.stringify(body) : undefined) });
  } catch {
    throw new Error('DynaHost\'s own program does not answer. Close the app and open it again.');
  }
  const data = await res.json().catch(() => ({ error: `DynaHost answered ${res.status}.` }));
  if (!res.ok) throw new Error(data.error || `DynaHost answered ${res.status}.`);
  return data;
}
const get = (url) => api('GET', url);
const post = (url, body) => api('POST', url, body || {});

function toast(text, bad) {
  const t = h('div', { class: 'toast' + (bad ? ' bad' : ''), role: bad ? 'alert' : 'status' }, text);
  $('toasts').append(t);
  setTimeout(() => t.remove(), bad ? 9000 : 4000);
}
/** Runs something that may fail, and says so when it does. */
async function tryTo(work, button) {
  if (button) button.disabled = true;
  try {
    return await work();
  } catch (e) {
    toast(e.message, true);
    return undefined;
  } finally {
    if (button) button.disabled = false;
  }
}

function sheet(title, content, buttons, narrow, onClose) {
  let closed = false;
  const close = (result) => {
    if (closed) return;
    closed = true;
    $('modal').hidden = true;
    put($('modal'));
    if (onClose) onClose(result);
  };
  const box = h('div', { class: 'sheet' + (narrow ? ' narrow' : ''), role: 'dialog', 'aria-label': title }, h('header', null, h('h2', null, title), h('button', { class: 'btn small', onclick: close, 'aria-label': 'Close' }, '✕')), h('div', { class: 'in' }, content), buttons ? h('footer', null, buttons(close)) : null);
  put($('modal'), box);
  $('modal').hidden = false;
  const first = box.querySelector('input, select, textarea, footer .btn');
  if (first) first.focus();
  return close;
}
function confirmBox(title, text, yes, danger) {
  return new Promise((resolve) => {
    let answered = false;
    const answer = (value) => {
      if (answered) return;
      answered = true;
      resolve(value);
    };
    sheet(title, h('p', null, text), (close) => [
      h('button', { class: 'btn', onclick: () => close(false) }, 'Cancel'),
      h('button', { class: 'btn ' + (danger ? 'red' : 'gold'), onclick: () => close(true) }, yes),
    ], true, (result) => answer(result === true));
  });
}
function askText(title, label, value, yes) {
  return new Promise((resolve) => {
    const input = h('input', { type: 'text', value: value || '', style: 'width:100%' });
    const done = (close, v) => (close(), resolve(v));
    const close = sheet(title, [h('p', null, label), input], (c) => [h('button', { class: 'btn', onclick: () => done(c, null) }, 'Cancel'), h('button', { class: 'btn gold', onclick: () => done(c, input.value.trim()) }, yes)], true);
    input.addEventListener('keydown', (e) => e.key === 'Enter' && done(close, input.value.trim()));
  });
}

const size = (n) => (n >= 1073741824 ? (n / 1073741824).toFixed(1) + ' GB' : n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : n >= 1024 ? Math.round(n / 1024) + ' KB' : n + ' B');
const when = (ms) => new Date(ms).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
const cur = () => S.servers.get(S.id);
function copy(text) {
  (navigator.clipboard ? navigator.clipboard.writeText(text) : Promise.reject()).then(() => toast('Copied: ' + text), () => toast('Select the address and copy it by hand.', true));
}

/* ---------- the list of servers ---------- */
function drawSide() {
  const list = [...S.servers.values()];
  put($('servers'), 
    ...list.map((s) =>
      h('button', { class: 'srv' + (s.id === S.id ? ' on' : ''), onclick: () => open(s.id) }, h('span', { class: 'dot ' + s.state, title: STATES[s.state] }), h('div', null, h('b', null, s.name), h('small', null, `${s.softwareName} ${s.version || ''} · ${s.state === 'running' ? s.players.length + ' playing' : STATES[s.state]}`))),
    ),
    list.length ? null : h('div', { class: 'empty' }, 'No servers yet.'),
  );
  put($('foot'), S.info.demo ? h('span', { class: 'demo' }, 'Preview: the servers here are stand-ins that only talk like a server. Nobody can join them.') : null, `DynaHost ${S.info.version}`);
}

function open(id) {
  S.id = id;
  S.path = '';
  S.editing = null;
  drawSide();
  drawMain();
}

/* ---------- one server ---------- */
function drawMain() {
  const s = cur();
  const main = $('main');
  if (!s) {
    put(main, 
      h('div', { class: 'welcome' }, h('img', { src: 'icon.png', alt: '' }), h('h1', null, 'Your own Minecraft server'), h('p', null, 'DynaHost runs Minecraft servers on this PC. Pick a kind, a version and a game, and it fetches what is needed, starts the server and tells you the address your friends type in.'), h('p', null, h('button', { class: 'btn gold', style: 'padding:12px 26px;font-size:16px', onclick: newServer }, 'Create a server'))),
    );
    return;
  }
  put(main, h('div', { class: 'head', id: 'head' }), h('div', { class: 'body', id: 'body' }));
  drawHead();
  drawTab();
}

function drawHead() {
  const s = cur();
  const head = $('head');
  if (!s || !head) return;
  const busy = ['starting', 'running', 'stopping'].includes(s.state);
  const act = (name) => (e) => tryTo(() => post(`servers/${s.id}/${name}`), e.currentTarget);
  const buttons = [];
  if (s.state === 'stopped' || s.state === 'crashed') buttons.push(h('button', { class: 'btn green', onclick: act('start') }, '▶ Start'));
  if (s.state === 'running' || s.state === 'starting') buttons.push(h('button', { class: 'btn', onclick: act('restart'), disabled: s.state !== 'running' }, '↻ Restart'), h('button', { class: 'btn red', onclick: act('stop') }, '■ Stop'));
  if (s.state === 'stopping') buttons.push(h('button', { class: 'btn red', title: 'Ends it at once. The last minutes of play may be lost.', onclick: async (e) => (await confirmBox('End it by force?', 'The server is saving the world. Ending it now may lose the last minutes of play.', 'End it now', true)) && act('kill')(e) }, 'End by force'));
  if (s.state === 'broken') buttons.push(h('button', { class: 'btn gold', onclick: act('reinstall') }, 'Download again'));
  const port = s.port;
  const chips = [];
  if (busy) {
    chips.push(h('div', { class: 'chip' }, h('small', null, 'On this PC'), h('code', null, `localhost${port === 25565 ? '' : ':' + port}`), h('button', { class: 'btn small', onclick: () => copy(`localhost${port === 25565 ? '' : ':' + port}`) }, 'Copy')));
    if (s.lan) chips.push(h('div', { class: 'chip' }, h('small', null, 'Same Wi-Fi'), h('code', null, `${s.lan}${port === 25565 ? '' : ':' + port}`), h('button', { class: 'btn small', onclick: () => copy(`${s.lan}${port === 25565 ? '' : ':' + port}`) }, 'Copy')));
    if (s.bedrock) chips.push(h('div', { class: 'chip' }, h('small', null, 'Bedrock'), h('code', null, `${s.lan || 'this PC'} port ${s.bedrockPort}`)));
    chips.push(h('div', { class: 'chip' }, h('small', null, 'Friends elsewhere'), h('button', { class: 'btn link', onclick: farAway }, 'How?')));
  }
  put(head, 
    h('div', { class: 'row' }, h('h1', { title: s.name }, s.name), h('span', { class: 'pill ' + s.state }, STATES[s.state]), h('span', { class: 'grow' }), buttons),
    h('p', { class: 'sub' }, `${s.softwareName}${s.version ? ' ' + s.version : ''}${s.presetName && s.preset !== 'survival' ? ' · ' + s.presetName : ''}${s.modpack ? ' · ' + s.modpack.title : ''} · ${s.ram} MB${s.state === 'running' ? ` · ${s.players.length} playing` : ''}${s.playCommand && s.state === 'running' ? ` · players type ${s.playCommand}` : ''}`),
    chips.length ? h('div', { class: 'addr' }, chips) : h('div', { style: 'height:10px' }),
    s.problem ? h('div', { class: 'problem', role: 'alert' }, s.problem) : null,
    s.job ? h('div', { class: 'job' }, s.job.total ? `${s.job.text} (${s.job.total > 100000 ? size(s.job.done) + ' of ' + size(s.job.total) : s.job.done + ' of ' + s.job.total})` : s.job.text + '…', h('div', { class: 'bar' + (s.job.total ? '' : ' unknown') }, h('i', { style: s.job.total ? `width:${Math.min(100, Math.round((s.job.done / s.job.total) * 100))}%` : null }))) : null,
    h('div', { class: 'tabs', role: 'tablist' }, [['console', 'Console'], ['players', 'Players'], ['addons', s.addonKind === 'mods' ? 'Mods' : 'Plugins'], ['files', 'Files'], ['backups', 'Worlds & backups'], ['settings', 'Settings']].map(([id, name]) => h('button', { class: 'tab' + (S.tab === id ? ' on' : ''), role: 'tab', 'aria-selected': S.tab === id ? 'true' : 'false', onclick: () => ((S.tab = id), (S.editing = null), drawHead(), drawTab()) }, name))),
  );
}

function farAway() {
  const s = cur();
  sheet('Friends who are not on your Wi-Fi', [
    h('p', null, 'On the same Wi-Fi, friends type the "Same Wi-Fi" address and are in. For friends elsewhere, the internet has to be shown the way to this PC. DynaHost does not do that for you; there are two usual ways:'),
    h('h4', null, '1. Port forwarding (free, in your router)'),
    h('p', null, `Open your router's page, find "Port forwarding", and send port ${s.port} (TCP)${s.bedrock ? ` and port ${s.bedrockPort} (UDP, for Bedrock)` : ''} to this PC (${s.lan || 'its address on your network'}). Friends then type your public IP address (search the web for "what is my IP")${s.port === 25565 ? '' : ' followed by :' + s.port}. Some internet providers, mobile ones above all, do not allow this.`),
    h('h4', null, '2. A tunnel service'),
    h('p', null, 'A program such as playit.gg runs beside the server and gives you an address to hand out, with no router settings. You install it yourself and point it at port ' + s.port + '.'),
    h('p', null, 'Either way, Windows may ask once whether Java may be reached from the network: allow it for private networks.'),
  ], (close) => h('button', { class: 'btn gold', onclick: close }, 'Got it'));
}

function drawTab() {
  const body = $('body');
  if (!body || !cur()) return;
  body.className = 'body' + (S.tab === 'console' ? ' flush' : '');
  const draw = { console: tabConsole, players: tabPlayers, addons: tabAddons, files: tabFiles, backups: tabBackups, settings: tabSettings }[S.tab];
  const id = S.id;
  const tab = S.tab;
  Promise.resolve(draw(body)).catch((e) => {
    if (S.id === id && S.tab === tab) put(body, h('div', { class: 'problem' }, e.message));
  });
}
/** True while the screen still shows what an answer was asked for. */
const still = (id, tab) => S.id === id && S.tab === tab;

/* ---------- console ---------- */
function lineEl(l) {
  const kind = l.kind === 'out' && /\b(WARN|WARNING)\b/.test(l.text) ? 'warn' : l.kind === 'out' && /\b(ERROR|SEVERE|FATAL)\b|Exception/.test(l.text) ? 'err' : l.kind;
  return h('div', { class: kind }, l.text);
}
async function tabConsole(body) {
  const id = S.id;
  const log = h('div', { class: 'log', id: 'log', tabindex: '0', 'aria-label': 'Console' });
  const input = h('input', { type: 'text', id: 'cmd', placeholder: 'Type a command, for example: say Hello, or: time set day', autocomplete: 'off', spellcheck: 'false' });
  const send = () =>
    tryTo(async () => {
      const text = input.value.trim();
      if (!text) return;
      await post(`servers/${id}/command`, { text });
      S.history.push(text);
      S.historyAt = S.history.length;
      input.value = '';
    });
  input.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') send();
    else if (e.key === 'ArrowUp' && S.historyAt > 0) input.value = S.history[--S.historyAt];
    else if (e.key === 'ArrowDown' && S.historyAt < S.history.length) input.value = S.history[++S.historyAt] || '';
  });
  put(body, log, h('div', { class: 'cmd' }, input, h('button', { class: 'btn', onclick: send }, 'Send')));
  const { lines } = await get(`servers/${id}/console`);
  if (!still(id, 'console')) return;
  log.dataset.last = lines.length ? lines[lines.length - 1].n : 0;
  put(log, ...lines.map(lineEl), lines.length ? null : h('div', { class: 'app' }, 'Nothing yet. Press Start, and what the server says appears here.'));
  log.scrollTop = log.scrollHeight;
}
function addLine(id, l) {
  const log = $('log');
  if (!log || id !== S.id || S.tab !== 'console' || Number(log.dataset.last || 0) >= l.n) return;
  const atEnd = log.scrollHeight - log.scrollTop - log.clientHeight < 60;
  if (log.dataset.last === '0') put(log);
  log.dataset.last = l.n;
  log.append(lineEl(l));
  while (log.childElementCount > 1500) log.firstElementChild.remove();
  if (atEnd) log.scrollTop = log.scrollHeight;
}

/* ---------- players ---------- */
async function tabPlayers(body) {
  const id = S.id;
  const p = await get(`servers/${id}/players`);
  if (!still(id, 'players')) return;
  const keep = document.activeElement && document.activeElement.id === 'who' ? document.activeElement.value : ($('who') || {}).value || '';
  const act = (action, name, ask) => async (e) => {
    const who = name || $('who').value.trim();
    if (!who) return toast('Type a player\'s name first.', true);
    if (ask && !(await confirmBox(ask[0], ask[1].replace('%', who), ask[2], true))) return;
    await tryTo(() => post(`servers/${id}/players`, { action, name: who }), e.currentTarget);
    setTimeout(() => still(id, 'players') && drawTab(), 700);
  };
  const banAsk = ['Ban this player?', '% will not be able to join until you lift the ban.', 'Ban'];
  const group = (title, names, none, buttons) => h('div', { class: 'card' }, h('h3', null, `${title} (${names.length})`), names.length ? h('div', { class: 'list' }, names.map((n) => h('div', { class: 'item' }, h('span', { class: 'name' }, n), buttons(n)))) : h('div', { class: 'empty' }, none));
  const b = (label, handler, cls) => h('button', { class: 'btn small ' + (cls || ''), disabled: !p.running, onclick: handler }, label);
  const who = h('input', { type: 'text', id: 'who', placeholder: 'Player name', value: keep, maxlength: '24' });
  put(body, 
    p.running ? null : h('div', { class: 'job' }, 'The lists below are as the server left them. To change them, start the server: it is the server that looks each player up.'),
    h('div', { class: 'card' }, h('h3', null, 'A player by name'), h('div', { class: 'rowf' }, who, b('Make admin', act('op')), b('Add to guest list', act('allow')), b('Ban', act('ban', null, banAsk), 'red'))),
    h('div', { class: 'grid2' },
      group('Playing now', p.online, p.running ? 'Nobody is on the server.' : 'The server is not running.', (n) => [b('Make admin', act('op', n)), b('Kick', act('kick', n)), b('Ban', act('ban', n, banAsk), 'red')]),
      group('Admins', p.admins, 'No admins. An admin may use every command in the game.', (n) => [b('Remove', act('deop', n))]),
      group(`Guest list${p.whitelist ? ' — on: only these may join' : ' — off: anyone may join'}`, p.allowed, 'Nobody is on the guest list. Switch it on in Settings ("Only the guest list may join").', (n) => [b('Remove', act('disallow', n))]),
      group('Banned', p.banned, 'Nobody is banned.', (n) => [b('Lift the ban', act('pardon', n))]),
    ),
    p.seen.length ? group('Were here before', p.seen, '', (n) => [b('Make admin', act('op', n)), b('Add to guest list', act('allow', n)), b('Ban', act('ban', n, banAsk), 'red')]) : null,
  );
}

/* ---------- add-ons ---------- */
async function tabAddons(body) {
  const id = S.id;
  const s = cur();
  const data = await get(`servers/${id}/addons`);
  if (!still(id, 'addons')) return;
  if (!data.kind) {
    put(body, h('div', { class: 'card' }, h('h3', null, 'No add-ons on this kind of server'), h('p', null, `A ${s.softwareName} server is the plain game. For plugins make a Paper server, for mods a Fabric, Forge or NeoForge server.`)));
    return;
  }
  const word = data.kind === 'mods' ? 'mod' : 'plugin';
  const again = (r) => {
    if (r && r.restartNeeded) toast('Restart the server for this to take effect.');
    if (still(id, 'addons')) drawTab();
  };
  const bedrock = s.canBedrock
    ? h('div', { class: 'card' }, h('div', { class: 'rowf' }, h('div', { style: 'flex:1' }, h('h3', null, 'Bedrock players'), h('p', { style: 'margin:0' }, `Lets phones, consoles and the Windows edition join this Java server (port ${s.bedrockPort}, UDP). Sets up the plugins Geyser and Floodgate, made for the newest Minecraft versions.`)), h('label', { class: 'switch', title: 'Bedrock players' }, h('input', { type: 'checkbox', checked: s.bedrock, 'aria-label': 'Bedrock players', onchange: (e) => tryTo(() => post(`servers/${id}/bedrock`, { on: e.target.checked }), e.target).then(again) }), h('i'))))
    : null;
  // A file of your own (a mod you made, or one downloaded elsewhere) goes straight into the mods or plugins folder.
  const own = h('input', { type: 'file', accept: '.jar', multiple: true, hidden: true, onchange: async (e) => {
    const added = [];
    for (const f of e.target.files) {
      if (!/\.jar$/i.test(f.name)) {
        toast(`"${f.name}" is not a .jar file, so it was left out.`, true);
        continue;
      }
      const r = await tryTo(() => api('POST', `servers/${id}/upload?path=${data.kind}&name=${encodeURIComponent(f.name)}`, null, f));
      if (r) added.push(r.name);
    }
    if (added.length) toast(`Added: ${added.join(', ')}. ${s.state === 'running' ? 'Restart the server for it to load' : 'Start the server'}: the Console then says whether it was loaded.`);
    if (still(id, 'addons')) drawTab();
  } });
  const results = h('div', { class: 'list', id: 'results' });
  const search = h('input', { type: 'search', placeholder: `Search Modrinth for ${word}s that fit ${s.softwareName} ${s.version || ''}`, value: S.addonQuery || '' });
  const find = async () => {
    S.addonQuery = search.value.trim();
    put(results, h('div', { class: 'empty' }, 'Searching…'));
    const r = await tryTo(() => get(`servers/${id}/addons/search?q=${encodeURIComponent(S.addonQuery)}`));
    if (!r || !still(id, 'addons')) return put(results);
    put(results, 
      r.example ? h('div', { class: 'empty' }, 'Preview: these are examples. The real app searches Modrinth.') : null,
      ...r.hits.map((x) => h('div', { class: 'item' }, h('span', { class: 'name' }, h('b', null, x.title), ` by ${x.author}`, h('small', null, x.description)), h('span', { class: 'meta' }, `${x.downloads >= 1e6 ? (x.downloads / 1e6).toFixed(1) + 'M' : Math.round(x.downloads / 1000) + 'K'} downloads`), h('button', { class: 'btn small gold', onclick: (e) => tryTo(async () => { const done = await post(`servers/${id}/addons/install`, { project: x.project, title: x.title }); toast(`Installed: ${done.installed.join(', ')}`); again(done); }, e.currentTarget) }, 'Install'))),
      r.hits.length ? null : h('div', { class: 'empty' }, `Nothing found for this server's kind and version.`),
    );
  };
  search.addEventListener('keydown', (e) => e.key === 'Enter' && find());
  put(body, 
    bedrock,
    h('div', { class: 'card' }, h('div', { class: 'rowf' }, h('h3', { style: 'flex:1;margin:0' }, `Installed ${word}s (${data.items.length})`), own, h('button', { class: 'btn small gold', title: `Choose .jar files on this PC to put into the ${data.kind} folder`, onclick: () => own.click() }, 'Add from this PC'), data.items.length ? h('button', { class: 'btn small', onclick: (e) => tryTo(async () => { const r = await post(`servers/${id}/addons/update`); toast(r.updated.length ? `Updated: ${r.updated.join(', ')}` : 'Everything is up to date.'); again(r); }, e.currentTarget) }, 'Update all') : null),
      data.items.length ? h('div', { class: 'list', style: 'margin-top:8px' }, data.items.map((a) => h('div', { class: 'item' + (a.enabled ? '' : ' off') }, h('label', { class: 'switch', title: a.enabled ? 'On' : 'Off' }, h('input', { type: 'checkbox', checked: a.enabled, 'aria-label': `${a.title} on`, onchange: (e) => tryTo(() => post(`servers/${id}/addons/toggle`, { file: a.file, enabled: e.target.checked })).then(again) }), h('i')), h('span', { class: 'name' }, a.title, a.loaded === true ? h('span', { class: 'tag good', title: 'The server named it when it started' }, 'Loaded') : a.loaded === false ? h('span', { class: 'tag bad', title: 'The server never named it when it started' }, 'Not loaded') : null, h('small', null, a.file + (a.madeFor && data.kind === 'mods' ? ` · says it is for Minecraft ${a.madeFor}` : '')), a.problem ? h('small', { class: 'err' }, a.problem) : null), h('span', { class: 'meta' }, `${a.version ? a.version + ' · ' : ''}${size(a.size)}`), h('button', { class: 'btn small red', onclick: async (e) => (await confirmBox(`Remove this ${word}?`, `${a.title} is deleted from the server. Its settings stay.`, 'Remove', true)) && tryTo(() => post(`servers/${id}/addons/remove`, { file: a.file }), e.currentTarget).then(again) }, 'Remove')))) : h('div', { class: 'empty' }, `None yet. Find some below, or press "Add from this PC" to put in a .jar of your own.`)),
    h('div', { class: 'card' }, h('h3', null, `How to tell that a ${word} runs`), h('p', { style: 'margin:0' }, `Start the server and open the Console. Before the start, DynaHost lists every ${word} in the server. Once the server is up, it says which ones the server loaded and which it never named, and marks them here as Loaded or Not loaded.`)),
    h('div', { class: 'card' }, h('h3', null, `Find ${word}s`), h('div', { class: 'rowf' }, search, h('button', { class: 'btn', onclick: find }, 'Search')), results),
  );
  find();
}

/* ---------- files ---------- */
async function tabFiles(body) {
  const id = S.id;
  if (S.editing) return editFile(body);
  const data = await get(`servers/${id}/files?path=${encodeURIComponent(S.path)}`);
  if (!still(id, 'files')) return;
  const here = data.path;
  const join = (name) => (here ? here + '/' : '') + name;
  const go = (p) => ((S.path = p), drawTab());
  const parts = here ? here.split('/') : [];
  const crumbs = h('div', { class: 'crumbs' }, h('button', { onclick: () => go('') }, cur().name), parts.map((part, i) => [h('span', null, '›'), h('button', { onclick: () => go(parts.slice(0, i + 1).join('/')) }, part)]));
  const pick = h('input', { type: 'file', multiple: true, hidden: true, onchange: async (e) => {
    for (const f of e.target.files) await tryTo(() => api('POST', `servers/${id}/upload?path=${encodeURIComponent(here)}&name=${encodeURIComponent(f.name)}`, null, f));
    toast('Uploaded.');
    drawTab();
  } });
  put(body, 
    h('div', { class: 'rowf', style: 'margin-bottom:8px' }, crumbs, h('span', { class: 'grow' }), pick, h('button', { class: 'btn small', onclick: () => pick.click() }, 'Upload'), h('button', { class: 'btn small', onclick: async () => { const name = await askText('New folder', 'Its name:', '', 'Create'); if (name) await tryTo(() => post(`servers/${id}/files/mkdir`, { path: join(name) })).then(drawTab); } }, 'New folder'), inApp ? h('button', { class: 'btn small', onclick: () => window.dynahost.openFolder(cur().folder) }, 'Open in Explorer') : null),
    h('div', { class: 'card' }, data.items.length ? h('div', { class: 'list' }, data.items.map((f) => h('div', { class: 'item' }, h('span', { class: 'name', style: f.dir || f.text ? 'cursor:pointer' : null, title: f.dir ? 'Open the folder' : f.text ? 'Edit' : null, tabindex: f.dir || f.text ? '0' : null, role: f.dir || f.text ? 'button' : null, onclick: () => (f.dir ? go(join(f.name)) : f.text ? ((S.editing = join(f.name)), drawTab()) : null), onkeydown: (e) => e.key === 'Enter' && e.currentTarget.click() }, h('i', { class: 'ico ' + (f.dir ? 'dir' : f.text ? 'txt' : 'bin') }), f.name), h('span', { class: 'meta' }, f.dir ? '' : size(f.size)), f.dir ? null : h('a', { class: 'btn small', href: `api/servers/${id}/download?path=${encodeURIComponent(join(f.name))}`, download: f.name }, 'Save a copy'), h('button', { class: 'btn small', onclick: async () => { const name = await askText('Rename', 'The new name:', f.name, 'Rename'); if (name && name !== f.name) await tryTo(() => post(`servers/${id}/files/rename`, { path: join(f.name), name })).then(drawTab); } }, 'Rename'), h('button', { class: 'btn small red', onclick: async () => (await confirmBox('Delete?', `"${f.name}"${f.dir ? ' and everything in it' : ''} is deleted for good.`, 'Delete', true)) && tryTo(() => post(`servers/${id}/files/delete`, { path: join(f.name) })).then(drawTab) }, 'Delete')))) : h('div', { class: 'empty' }, 'This folder is empty.')),
  );
}
async function editFile(body) {
  const id = S.id;
  const file = S.editing;
  let data;
  try {
    data = await get(`servers/${id}/file?path=${encodeURIComponent(file)}`);
  } catch (e) {
    S.editing = null;
    toast(e.message, true);
    return drawTab();
  }
  if (!still(id, 'files')) return;
  const area = h('textarea', { class: 'editor', spellcheck: 'false', 'aria-label': file });
  area.value = data.text;
  const back = () => ((S.editing = null), drawTab());
  put(body, 
    h('div', { class: 'rowf', style: 'margin-bottom:10px' }, h('b', { style: 'flex:1' }, file), h('button', { class: 'btn', onclick: async () => (area.value === data.text || (await confirmBox('Leave without saving?', 'Your changes to this file are lost.', 'Leave', true))) && back() }, 'Close'), h('button', { class: 'btn gold', onclick: (e) => tryTo(async () => { const r = await api('PUT', `servers/${id}/file`, { path: file, text: area.value }); data.text = area.value; toast(r.restartNeeded ? 'Saved. Restart the server for it to take effect.' : 'Saved.'); }, e.currentTarget) }, 'Save')),
    area,
  );
}

/* ---------- worlds and backups ---------- */
async function tabBackups(body) {
  const id = S.id;
  const data = await get(`servers/${id}/backups`);
  if (!still(id, 'backups')) return;
  const s = cur();
  const stopped = !['starting', 'running', 'stopping', 'installing'].includes(s.state);
  const pick = h('input', { type: 'file', accept: '.zip', hidden: true, onchange: async (e) => {
    const f = e.target.files[0];
    if (!f) return;
    if (!(await confirmBox('Bring in this world?', `"${f.name}" becomes this server's world. The world it has now is backed up first.`, 'Bring it in'))) return;
    const r = await tryTo(() => api('POST', `servers/${id}/world?name=${encodeURIComponent(f.name)}`, null, f));
    if (r) toast(`The world is in (${r.files} files).${r.kept ? ' The old one is in the backups.' : ''}`);
    if (still(id, 'backups')) drawTab();
  } });
  put(body, 
    h('div', { class: 'card' }, h('h3', null, 'Back up the world'), h('p', null, data.worlds.length ? `Saves a copy of ${data.worlds.join(', ')} as a zip. Works while the server runs.` : 'This server has no world yet. Start it once and it makes one.'), h('div', { class: 'rowf' }, h('button', { class: 'btn gold', disabled: !data.worlds.length, onclick: (e) => tryTo(async () => { const r = await post(`servers/${id}/backups`, {}); toast(`Backup made (${size(r.size)}).`); if (still(id, 'backups')) drawTab(); }, e.currentTarget) }, 'Back up now'), inApp ? h('button', { class: 'btn', onclick: () => window.dynahost.openFolder(data.folder) }, 'Open the backups folder') : null)),
    h('div', { class: 'card' }, h('h3', null, `Backups (${data.items.length})`), data.items.length ? h('div', { class: 'list' }, data.items.map((b) => h('div', { class: 'item' }, h('span', { class: 'name' }, b.name.replace(/\.zip$/, ''), h('small', null, when(b.made))), h('span', { class: 'meta' }, size(b.size)), h('a', { class: 'btn small', href: `api/servers/${id}/backups/download?name=${encodeURIComponent(b.name)}`, download: b.name }, 'Save a copy'), h('button', { class: 'btn small', disabled: !stopped, title: stopped ? null : 'Stop the server first', onclick: async (e) => (await confirmBox('Put this backup back?', 'The world as it is now is replaced by this backup. What was built since is lost.', 'Put it back', true)) && tryTo(async () => { await post(`servers/${id}/backups/restore`, { name: b.name }); toast('The backup is back in place.'); }, e.currentTarget) }, 'Put back'), h('button', { class: 'btn small red', onclick: async () => (await confirmBox('Delete this backup?', 'It is deleted for good.', 'Delete', true)) && tryTo(() => post(`servers/${id}/backups/delete`, { name: b.name })).then(() => still(id, 'backups') && drawTab()) }, 'Delete')))) : h('div', { class: 'empty' }, 'No backups yet.')),
    h('div', { class: 'card' }, h('h3', null, 'Bring in a world'), h('p', null, 'A Java-edition world as a .zip (a single-player save, or one downloaded). The server must be stopped.'), pick, h('button', { class: 'btn', disabled: !stopped, onclick: () => pick.click() }, 'Choose a .zip')),
  );
}

/* ---------- application settings and updates ---------- */
function appAppearanceCard() {
  const labels = { dark: 'Dark', light: 'Light', system: 'Match my system' };
  const select = h('select', { 'data-theme-choice': '', 'aria-label': 'Theme', onchange: (e) => { setTheme(e.target.value); toast(`Theme: ${labels[themePreference]}.`); } },
    Object.entries(labels).map(([value, label]) => h('option', { value, selected: themePreference === value }, label)));
  return h('div', { class: 'card' }, h('h3', null, 'Appearance'), h('p', null, 'Choose how DynaHost looks. Your choice is kept on this PC.'),
    h('div', { class: 'form' }, h('label', null, 'Theme'), h('div', null, select), h('div', { class: 'hint' }, 'Match my system follows the light or dark setting of Windows or your browser.')));
}

function appUpdateCard() {
  const card = h('div', { class: 'card' }, h('h3', null, 'DynaHost application'), h('p', null, `Version ${S.info.version}`));
  if (!inApp) {
    card.append(h('p', null, 'Application updates are available in the Windows desktop app.'));
    return card;
  }
  const status = h('p', { class: 'hint update-status' }, 'Check for an application update.');
  const button = h('button', { class: 'btn gold' }, 'Check for updates');
  button.addEventListener('click', (e) => tryTo(async () => {
    try {
      status.textContent = 'Checking for updates…';
      const result = await window.dynahost.checkForUpdates();
      status.textContent = result.message;
      button.textContent = 'Check again';
      if (!result.updateAvailable || !result.canInstall) return;
      const yes = await confirmBox('Update DynaHost?', `Version ${result.latestVersion} will be downloaded and installed. Your servers, worlds and settings will stay where they are.`, 'Update now');
      if (!yes) return;
      status.textContent = 'Downloading update…';
      const started = await window.dynahost.installUpdate();
      if (started.message) status.textContent = started.message;
    } catch (e) {
      status.textContent = e.message;
      throw e;
    }
  }, e.currentTarget));
  card.append(status, button);
  return card;
}

function listenForUpdateStatus() {
  if (!inApp || !window.dynahost.onUpdateStatus) return;
  window.dynahost.onUpdateStatus((status) => {
    document.querySelectorAll('.update-status').forEach((el) => {
      if (status.state === 'downloading') {
        const progress = status.total ? ` (${size(status.done)} of ${size(status.total)})` : '';
        el.textContent = `Downloading DynaHost ${status.version || ''}${progress}…`;
      } else if (status.state === 'restarting') {
        el.textContent = 'Update ready. DynaHost will restart…';
      } else if (status.state === 'error') {
        el.textContent = status.message;
      }
    });
  });
}

/* ---------- settings ---------- */
async function tabSettings(body) {
  const id = S.id;
  const v = await get(`servers/${id}/settings`);
  if (!still(id, 'settings')) return;
  const s = cur();
  const f = {};
  const text = (key, extra) => (f[key] = h('input', { type: 'text', value: v[key], ...extra }));
  const num = (key, min, max, step) => (f[key] = h('input', { type: 'number', value: v[key], min, max, step: step || 1 }));
  const sel = (key, options) => (f[key] = h('select', null, options.map(([val, label]) => h('option', { value: val, selected: String(v[key]) === String(val) }, label))));
  const sw = (key) => h('label', { class: 'switch' }, (f[key] = h('input', { type: 'checkbox', checked: v[key] })), h('i'));
  const row = (label, input, hint) => [h('label', null, label), h('div', null, input), hint ? h('div', { class: 'hint' }, hint) : null];
  const save = (e) =>
    tryTo(async () => {
      const out = {};
      for (const [k, el] of Object.entries(f)) out[k] = el.type === 'checkbox' ? el.checked : el.type === 'number' ? Number(el.value) : el.value;
      const r = await api('PUT', `servers/${id}/settings`, out);
      toast(r.restartNeeded ? 'Saved. Restart the server for it to take effect.' : 'Saved.');
    }, e.currentTarget);
  const stopped = !['starting', 'running', 'stopping', 'installing'].includes(s.state);
  put(body,
    appUpdateCard(),
    h('div', { class: 'card' }, h('h3', null, 'The server'), h('div', { class: 'form' },
      row('Name', text('name', { maxlength: '40' })),
      row('Memory (MB)', num('ram', 512, v.maxRam, 256), `This PC can spare up to ${v.maxRam} MB. 2048 is enough for a few friends; mod packs want 4096 or more.`),
      row('Port', num('port', 1024, 65535), 'The number after the colon in the address. 25565 is Minecraft\'s usual one.'),
      row('Start again after a crash', sw('autoRestart'), 'At most three times in ten minutes.'),
      row('Java', sel('java', [[0, `Chosen for you (Java ${v.javaNeeded})`], [8, 'Java 8'], [17, 'Java 17'], [21, 'Java 21'], [25, 'Java 25']]), 'DynaHost fetches the Java a server needs by itself. Change this only when a server asks for another.'),
    )),
    h('div', { class: 'card' }, h('h3', null, 'The game'), h('div', { class: 'form' },
      row('Line shown in the server list', text('motd', { maxlength: '120' })),
      row('Most players at once', num('maxPlayers', 1, 500)),
      row('Game mode', sel('gamemode', [['survival', 'Survival'], ['creative', 'Creative'], ['adventure', 'Adventure'], ['spectator', 'Spectator']])),
      row('Difficulty', sel('difficulty', [['peaceful', 'Peaceful'], ['easy', 'Easy'], ['normal', 'Normal'], ['hard', 'Hard']])),
      row('Players can hurt each other', sw('pvp')),
      row('Only the guest list may join', sw('whitelist'), 'The guest list is under Players.'),
      row('Command blocks', sw('commandBlocks')),
      row('How far players see (chunks)', num('viewDistance', 2, 32), 'Lower is easier on this PC.'),
      row('Check accounts with Minecraft', sw('onlineMode'), 'On: only bought Java accounts can join, and nobody can pose as another player. Off, anyone can join under any name, an admin\'s included: use a sign-in add-on then.'),
      v.eula ? null : row('Accept Minecraft\'s EULA', sw('eula'), 'https://aka.ms/MinecraftEULA'),
    ), h('div', { style: 'margin-top:14px' }, h('button', { class: 'btn gold', onclick: save }, 'Save settings'))),
    h('div', { class: 'card' }, h('h3', null, 'More'), h('div', { class: 'rowf' },
      h('button', { class: 'btn', disabled: !stopped || s.software === 'custom', title: 'Fetches the server\'s own file again: mends a broken setup and brings the newest build of this version. The world stays.', onclick: (e) => tryTo(() => post(`servers/${id}/reinstall`), e.currentTarget) }, 'Download again'),
      h('button', { class: 'btn', disabled: !stopped, onclick: (e) => tryTo(async () => { const c = await post(`servers/${id}/duplicate`); toast(`Copied as "${c.name}".`); }, e.currentTarget) }, 'Copy this server'),
      inApp ? h('button', { class: 'btn', onclick: () => window.dynahost.openFolder(s.folder) }, 'Open its folder') : null,
      h('span', { class: 'grow' }),
      h('button', { class: 'btn red', disabled: !stopped, onclick: async () => {
        const keep = h('input', { type: 'checkbox', checked: true, id: 'keepb' });
        const yes = await new Promise((resolve) => sheet('Delete this server?', [h('p', null, `"${s.name}", its world and its settings are deleted for good.`), h('label', { class: 'check' }, keep, h('span', null, 'Keep its backups'))], (close) => [h('button', { class: 'btn', onclick: () => (close(), resolve(false)) }, 'Cancel'), h('button', { class: 'btn red', onclick: () => (close(), resolve(true)) }, 'Delete')], true));
        if (yes) await tryTo(() => api('DELETE', `servers/${id}${keep.checked ? '' : '?backups=1'}`));
      } }, 'Delete server'),
    )),
  );
}

/* ---------- a new server ---------- */
function newServer() {
  const info = S.info;
  const o = { mode: 'kind', software: 'paper', version: '', preset: 'survival', ram: Math.min(2048, info.maxRam), port: info.nextPort, bedrock: false, eula: false, name: '', pack: null };
  const box = h('div');
  const errorLine = h('span', { class: 'err', role: 'alert', style: 'flex:1' });
  let versions = [];
  let note = '';
  const island = (p) => p.island && (!['paper', 'purpur'].includes(o.software) || !o.version || Number(o.version.split('.')[0]) < 26);
  async function loadVersions() {
    versions = [];
    note = 'Fetching the list of versions…';
    draw();
    const want = o.software;
    try {
      const r = await get(`versions?software=${want}`);
      if (want !== o.software) return;
      versions = r.versions;
      note = r.cached ? 'No connection: this is the list from last time. Only versions downloaded before can be set up now.' : '';
      if (!versions.includes(o.version)) o.version = versions[0] || '';
    } catch (e) {
      if (want !== o.software) return;
      note = e.message;
    }
    if (island(info.presets.find((p) => p.id === o.preset))) o.preset = 'survival';
    draw();
  }
  async function findPacks(q) {
    const list = box.querySelector('#packs');
    if (!list) return;
    put(list, h('div', { class: 'empty' }, 'Searching…'));
    const r = await tryTo(() => get(`packs/search?q=${encodeURIComponent(q)}`));
    if (!r || !list.isConnected) return;
    put(list, r.example ? h('div', { class: 'empty' }, 'Preview: these are examples. The real app searches Modrinth.') : null, ...r.hits.map((x) => h('button', { class: 'pick' + (o.pack && o.pack.project === x.project ? ' on' : ''), style: 'width:100%;margin-bottom:6px', onclick: () => { o.pack = x; if (!o.name) o.name = x.title.slice(0, 40); o.ram = Math.min(Math.max(o.ram, 4096), info.maxRam); draw(); } }, h('b', null, x.title), h('small', null, x.description))), r.hits.length ? null : h('div', { class: 'empty' }, 'Nothing found.'));
  }
  function draw() {
    const kind = info.software.find((x) => x.id === o.software);
    const nameIn = h('input', { type: 'text', value: o.name, placeholder: 'For example: Dyna Realm', maxlength: '40', style: 'width:100%', oninput: (e) => (o.name = e.target.value) });
    const common = [
      h('h4', null, 'Memory and port'),
      h('div', { class: 'rowf' }, h('input', { type: 'range', min: 512, max: info.maxRam, step: 256, value: o.ram, style: 'flex:1', 'aria-label': 'Memory', oninput: (e) => { o.ram = Number(e.target.value); e.target.nextSibling.textContent = `${o.ram} MB`; } }), h('b', { style: 'width:80px' }, `${o.ram} MB`), h('label', null, 'Port '), h('input', { type: 'number', min: 1024, max: 65535, value: o.port, style: 'width:90px', 'aria-label': 'Port', oninput: (e) => (o.port = Number(e.target.value)) })),
      h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: o.eula, onchange: (e) => (o.eula = e.target.checked) }), h('span', null, 'I accept ', h('a', { href: 'https://aka.ms/MinecraftEULA', target: '_blank', rel: 'noreferrer' }, 'Minecraft\'s End User Licence Agreement'), ', which Mojang asks of everyone who runs a server.')),
    ];
    const tabs = h('div', { class: 'seg', style: 'margin-bottom:14px' }, [['kind', 'Choose it myself'], ['pack', 'From a mod pack']].map(([id, label]) => h('button', { class: o.mode === id ? 'on' : '', onclick: () => { o.mode = id; draw(); if (id === 'pack') findPacks(''); } }, label)));
    if (o.mode === 'pack') {
      const q = h('input', { type: 'search', placeholder: 'Search Modrinth for a mod pack', onkeydown: (e) => e.key === 'Enter' && findPacks(e.target.value.trim()) });
      const old = box.querySelector('#packs');
      put(box, tabs, h('h4', null, 'Mod pack'), h('p', { style: 'color:var(--dim);margin-top:0' }, 'DynaHost makes a Fabric, Forge or NeoForge server of the right version and fills it with the pack\'s mods. Your friends install the same pack in their own game.'), h('div', { class: 'rowf', style: 'margin-bottom:8px' }, q, h('button', { class: 'btn', onclick: () => findPacks(q.value.trim()) }, 'Search')), old || h('div', { id: 'packs' }), h('h4', null, 'Name'), nameIn, common);
      if (old) for (const b of old.querySelectorAll('.pick')) b.classList.toggle('on', !!o.pack && b.firstChild.textContent === o.pack.title);
      return;
    }
    put(box, 
      tabs,
      h('h4', null, 'Name'), nameIn,
      h('h4', null, 'Kind of server'),
      h('div', { class: 'picks' }, info.software.map((x) => h('button', { class: 'pick' + (o.software === x.id ? ' on' : ''), 'aria-pressed': o.software === x.id ? 'true' : 'false', onclick: () => { o.software = x.id; o.version = ''; if (!x.bedrock) o.bedrock = false; loadVersions(); } }, h('b', null, x.name), h('small', null, x.about)))),
      h('h4', null, 'Minecraft version'),
      o.software === 'custom'
        ? h('div', { class: 'rowf' }, h('span', null, 'Java for your file:'), h('select', { 'aria-label': 'Java', onchange: (e) => (o.java = Number(e.target.value)) }, [8, 17, 21, 25].map((j) => h('option', { value: j, selected: (o.java || 21) === j }, `Java ${j}`))), h('span', { style: 'color:var(--dim)' }, 'After creating, upload your .jar under Files.'))
        : h('div', { class: 'rowf' }, h('select', { 'aria-label': 'Minecraft version', style: 'min-width:160px', disabled: !versions.length, onchange: (e) => { o.version = e.target.value; if (island(info.presets.find((p) => p.id === o.preset))) o.preset = 'survival'; draw(); } }, versions.map((v) => h('option', { value: v, selected: v === o.version }, v))), h('span', { style: 'color:var(--dim);flex:1' }, note || 'Choose the version your friends play. The newest is at the top.')),
      o.software === 'custom' ? null : [
        h('h4', null, 'Game'),
        h('div', { class: 'picks' }, info.presets.map((p) => h('button', { class: 'pick' + (o.preset === p.id ? ' on' : ''), disabled: island(p), 'aria-pressed': o.preset === p.id ? 'true' : 'false', title: island(p) ? 'Needs a Paper or Purpur server on Minecraft 26.1 or newer' : null, onclick: () => { o.preset = p.id; draw(); } }, h('b', null, p.name), h('small', null, island(p) ? 'Needs Paper or Purpur, Minecraft 26.1 or newer.' : p.about)))),
      ],
      kind.bedrock ? h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: o.bedrock, onchange: (e) => (o.bedrock = e.target.checked) }), h('span', null, 'Let Bedrock players join too (phones, consoles, Windows edition). Sets up Geyser and Floodgate; made for the newest Minecraft versions.')) : null,
      common,
    );
  }
  sheet('New server', box, (close) => [
    errorLine,
    h('button', { class: 'btn', onclick: close }, 'Cancel'),
    h('button', { class: 'btn gold', onclick: async (e) => {
      errorLine.textContent = '';
      e.currentTarget.disabled = true;
      try {
        let made;
        if (o.mode === 'pack') {
          if (!o.pack) throw new Error('Choose a mod pack.');
          made = await post('modpack', { project: o.pack.project, name: o.name, ram: o.ram, port: o.port, eula: o.eula });
        } else made = await post('servers', o);
        S.servers.set(made.id, made);
        S.tab = 'console';
        close();
        open(made.id);
      } catch (err) {
        errorLine.textContent = err.message;
        e.target.disabled = false;
      }
    } }, 'Create'),
  ]);
  draw();
  loadVersions();
}

/* ---------- start ---------- */
function listen() {
  const es = new EventSource('api/events');
  es.onmessage = (m) => {
    const ev = JSON.parse(m.data);
    if (ev.type === 'line') return addLine(ev.id, ev.line);
    if (ev.type === 'gone') {
      S.servers.delete(ev.id);
      if (S.id === ev.id) S.id = [...S.servers.keys()][0] || null;
      drawSide();
      return drawMain();
    }
    if (ev.type === 'server') {
      const before = S.servers.get(ev.id);
      S.servers.set(ev.id, ev.server);
      drawSide();
      if (ev.id !== S.id) return;
      drawHead();
      // The tabs whose buttons depend on whether the server runs are drawn anew when that changes.
      const moved = !before || before.state !== ev.server.state || before.players.join() !== ev.server.players.join() || before.bedrock !== ev.server.bedrock;
      const typing = document.activeElement && ['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement.tagName);
      if (moved && (S.tab === 'players' || ((S.tab === 'backups' || S.tab === 'addons') && !typing))) drawTab();
      else if (S.tab === 'addons' && !typing && before && before.loadedCount !== ev.server.loadedCount) drawTab();
    }
  };
  es.onerror = () => {};
}

async function boot() {
  S.info = await get('state');
  for (const s of S.info.servers) S.servers.set(s.id, s);
  S.id = S.info.servers.length ? S.info.servers[0].id : null;
  $('new').addEventListener('click', () => get('state').then((i) => ((S.info = i), newServer()), (e) => toast(e.message, true)));
  $('app-settings').addEventListener('click', () => sheet('DynaHost settings', [appAppearanceCard(), appUpdateCard()], (close) => h('button', { class: 'btn gold', onclick: close }, 'Close')));
  listenForUpdateStatus();
  document.addEventListener('keydown', (e) => e.key === 'Escape' && !$('modal').hidden && $('modal').querySelector('header .btn').click());
  drawSide();
  drawMain();
  listen();
}
boot().catch((e) => {
  put($('main'), h('div', { class: 'welcome' }, h('h1', null, 'DynaHost could not start'), h('p', null, e.message)));
});
