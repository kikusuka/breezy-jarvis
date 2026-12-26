const { contextBridge, ipcRenderer } = require('electron')
contextBridge.exposeInMainWorld('breezy', {
  say: text => ipcRenderer.invoke('say', text),
  settings: () => ipcRenderer.invoke('settings'),
  save: values => ipcRenderer.invoke('save', values)
})
