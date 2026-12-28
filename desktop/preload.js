const { contextBridge, ipcRenderer } = require('electron')
contextBridge.exposeInMainWorld('breezy', {
  confirm: (id, yes) => ipcRenderer.invoke('confirm', id, yes),
  speak: (text, speed) => ipcRenderer.invoke('speak', text, speed),
  setSpeaking: on => ipcRenderer.invoke('set-speaking', on),
  hidePop: () => ipcRenderer.invoke('hide-pop'),
  openFull: () => ipcRenderer.invoke('open-full'),
  hear: samples => ipcRenderer.invoke('hear', samples),
  say: text => ipcRenderer.invoke('say', text),
  prefs: () => ipcRenderer.invoke('prefs'),
  setPrefs: values => ipcRenderer.invoke('set-prefs', values),
  openResult: (index, name) => ipcRenderer.invoke('open-result', index, name),
  onNotice: show => ipcRenderer.on('notice', (_, text) => show(text)),
  onHidden: show => ipcRenderer.on('hidden', () => show()),
  onSummoned: show => ipcRenderer.on('summoned', () => show()),
  settings: () => ipcRenderer.invoke('settings'),
  save: values => ipcRenderer.invoke('save', values)
})
