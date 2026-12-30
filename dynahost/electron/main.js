'use strict';
// DynaHost's window. The program itself is in core/; this opens it in a window of its own,
// keeps the servers running in the background when asked, and stops them cleanly on the way out.
const path = require('path');
const fs = require('fs');
const { app, BrowserWindow, Menu, Tray, dialog, shell, ipcMain, nativeImage } = require('electron');
const { App } = require('../core/api');
const { AppUpdater } = require('./updater');

const args = process.argv.slice(1);
const flag = (name) => {
  const i = args.indexOf(`--${name}`);
  return i < 0 ? null : args[i + 1];
};
// --selftest <file.png>: open the window, save a picture of it, and leave. For the build's own check.
const selftest = flag('selftest');
const demo = args.includes('--demo');
// Servers, backups and downloads live in a folder of their own in the user's folder (C:\\Users\\you\\DynaHost):
// easy to find, and not in a place that OneDrive copies while a server writes to it.
const HOME = flag('home') ? path.resolve(flag('home')) : path.join(app.getPath('home'), 'DynaHost');
// A self test keeps the window's own odds and ends apart, so that it can run beside an open DynaHost.
if (selftest) app.setPath('userData', path.join(HOME, '.window'));

const ICON = path.join(__dirname, '..', 'assets', 'icon.png');
let core = null;
let win = null;
let tray = null;
let updater = null;
let leaving = false;

ipcMain.handle('app-update-check', () => {
  if (!updater) throw new Error('DynaHost is still starting.');
  return updater.check();
});
ipcMain.handle('app-update-install', () => {
  if (!updater) throw new Error('DynaHost is still starting.');
  return updater.install();
});

if (!selftest && !app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', show);
  app.whenReady().then(start).catch((e) => {
    dialog.showErrorBox('DynaHost could not start', String(e && e.message ? e.message : e));
    app.exit(1);
  });
}

function show() {
  if (!win) return;
  if (win.isMinimized()) win.restore();
  win.show();
  win.focus();
}

async function start() {
  const home = HOME;
  fs.mkdirSync(home, { recursive: true });
  core = new App({ home, demo });
  await core.listen();
  Menu.setApplicationMenu(null);
  win = new BrowserWindow({
    width: 1220,
    height: 800,
    minWidth: 940,
    minHeight: 600,
    backgroundColor: '#0b1026',
    title: 'DynaHost',
    icon: ICON,
    show: false,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  updater = new AppUpdater({
    app,
    onStatus: (status) => {
      if (win && !win.isDestroyed()) win.webContents.send('update-status', status);
    },
    beforeInstall: async () => {
      if (!core) throw new Error('DynaHost is still starting.');
      const busy = core.manager.list().find((s) => ['starting', 'running', 'stopping', 'installing'].includes(s.state));
      if (busy) throw new Error('Stop all servers and wait for their setup to finish before updating DynaHost.');
    },
  });
  // The window shows DynaHost's own page and nothing else; links to the web open in the browser.
  const own = (url) => url.startsWith(`http://127.0.0.1:${core.port}/`);
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https:\/\//.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
  win.webContents.on('will-navigate', (e, url) => {
    if (!own(url)) e.preventDefault();
  });
  win.webContents.session.on('will-download', (e, item) => {
    item.setSaveDialogOptions({ defaultPath: path.join(app.getPath('downloads'), decodeURIComponent(item.getFilename())) });
  });
  ipcMain.handle('open-folder', (e, target) => {
    const full = path.resolve(String(target || ''));
    // Only folders of DynaHost's own are opened.
    if ((full === home || full.startsWith(home + path.sep)) && fs.existsSync(full)) return shell.openPath(full);
    return 'not allowed';
  });
  win.on('close', onClose);
  win.once('ready-to-show', () => win.show());
  await win.loadURL(core.url());
  if (selftest) await takePicture(selftest);
}

async function takePicture(file) {
  try {
    const js = (code) => win.webContents.executeJavaScript(code);
    // Wait until the page has drawn itself (the list of servers, or the welcome), then one more moment.
    await js(`new Promise((done) => { const t = setInterval(() => { if (document.querySelector('.welcome, .head')) { clearInterval(t); setTimeout(done, 800); } }, 100); })`);
    if (args.includes('--selftest-start')) {
      // Press Start as a person would, and wait until the server says it is up (at most six minutes).
      const up = await js(`new Promise((done) => {
        const start = [...document.querySelectorAll('.head .btn')].find((b) => b.textContent.includes('Start'));
        if (!start) return done('no Start button');
        start.click();
        const t0 = Date.now();
        const t = setInterval(() => {
          const pill = document.querySelector('.head .pill');
          if (pill && pill.classList.contains('running')) { clearInterval(t); setTimeout(() => done('running'), 2500); }
          else if (Date.now() - t0 > 360000) { clearInterval(t); done('not up after six minutes: ' + (pill ? pill.textContent : '?')); }
        }, 250);
      })`);
      console.log(`selftest: ${up}`);
      if (up !== 'running') process.exitCode = 3;
    }
    const text = await win.webContents.executeJavaScript('document.body.innerText');
    const image = await win.webContents.capturePage();
    fs.mkdirSync(path.dirname(path.resolve(file)), { recursive: true });
    fs.writeFileSync(file, image.toPNG());
    fs.writeFileSync(file.replace(/\.png$/i, '.txt'), text);
    leaving = true;
    await core.close();
    app.exit(process.exitCode || 0);
  } catch (e) {
    console.error(e);
    app.exit(1);
  }
}

function onClose(e) {
  if (leaving) return;
  const n = core.manager.running();
  if (!n) {
    e.preventDefault();
    quit();
    return;
  }
  e.preventDefault();
  const choice = dialog.showMessageBoxSync(win, {
    type: 'question',
    title: 'DynaHost',
    message: n === 1 ? 'A server is running.' : `${n} servers are running.`,
    detail: 'Keep them running in the background (DynaHost stays beside the clock), or stop them and close?',
    buttons: ['Keep running', 'Stop and close', 'Cancel'],
    defaultId: 0,
    cancelId: 2,
    noLink: true,
  });
  if (choice === 0) toTray();
  else if (choice === 1) quit();
}

function toTray() {
  if (!tray) {
    tray = new Tray(nativeImage.createFromPath(ICON).resize({ width: 16, height: 16 }));
    tray.setToolTip('DynaHost: servers are running');
    tray.setContextMenu(
      Menu.buildFromTemplate([
        { label: 'Open DynaHost', click: show },
        { type: 'separator' },
        { label: 'Stop the servers and close', click: quit },
      ]),
    );
    tray.on('click', show);
  }
  win.hide();
}

/** Stops every server (each saves its world), then closes. */
async function quit() {
  if (leaving) return;
  leaving = true;
  try {
    if (core.manager.running() && win && !win.isDestroyed()) win.setTitle('DynaHost: stopping the servers…');
    await core.close();
  } finally {
    if (tray) tray.destroy();
    app.exit(0);
  }
}

app.on('window-all-closed', () => {});
app.on('before-quit', (e) => {
  if (!leaving) {
    e.preventDefault();
    quit();
  }
});
