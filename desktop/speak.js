const { app, ipcMain, utilityProcess } = require('electron')
const fs = require('fs')
const path = require('path')

const folder = () => app.isPackaged ? path.join(process.resourcesPath, 'voice') : path.join(__dirname, 'voice')
const waiting = new Map()
let worker = null
let count = 0

function start () {
  worker = utilityProcess.fork(path.join(__dirname, 'voice-worker.js'))
  worker.on('message', m => { waiting.get(m.id)?.(m.error ? null : m); waiting.delete(m.id) })
  worker.on('exit', () => { worker = null; waiting.forEach(done => done(null)); waiting.clear() })
}

// null means "no voice here", and the window falls back to a Windows voice
ipcMain.handle('speak', (_, text, speed) => {
  if (!fs.existsSync(path.join(folder(), 'voice.onnx'))) return null
  if (!worker) start()
  return new Promise(done => {
    const id = ++count
    waiting.set(id, done)
    worker.postMessage({ id, text: String(text).slice(0, 400), speed: speed >= 0.6 && speed <= 1.6 ? speed : 1, folder: folder() })
  })
})
