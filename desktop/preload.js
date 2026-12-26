const { contextBridge, ipcRenderer } = require('electron')
contextBridge.exposeInMainWorld('breezy', {
  say: text => ipcRenderer.invoke('say', text),
  openResult: (index, name) => ipcRenderer.invoke('open-result', index, name),
  onNotice: show => ipcRenderer.on('notice', (_, text) => show(text)),
  onSummoned: show => ipcRenderer.on('summoned', () => show()),
  settings: () => ipcRenderer.invoke('settings'),
  save: values => ipcRenderer.invoke('save', values)
})
