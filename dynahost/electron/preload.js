'use strict';
// The one thing the page may ask of the window: to open one of DynaHost's folders in Explorer.
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('dynahost', {
  openFolder: (folder) => ipcRenderer.invoke('open-folder', folder),
});
