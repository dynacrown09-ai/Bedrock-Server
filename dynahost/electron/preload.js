'use strict';
// The narrow window API: open a DynaHost folder and check or install an application update.
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('dynahost', {
  openFolder: (folder) => ipcRenderer.invoke('open-folder', folder),
  checkForUpdates: () => ipcRenderer.invoke('app-update-check'),
  installUpdate: () => ipcRenderer.invoke('app-update-install'),
  onUpdateStatus: (callback) => ipcRenderer.on('update-status', (_event, status) => callback(status)),
});
