const { app, ipcMain, utilityProcess } = require('electron')
const fs = require('fs')
const path = require('path')

const folder = () => app.isPackaged ? path.join(process.resourcesPath, 'voice') : path.join(__dirname, 'voice')
const waiting = new Map()
let worker = null
let count = 0

function start () {
  const mine = worker = utilityProcess.fork(path.join(__dirname, 'voice-worker.js'))
  worker.on('message', m => { waiting.get(m.id)?.(m.error ? null : m); waiting.delete(m.id) })
  worker.on('exit', () => {
    if (worker !== mine) return
    worker = null; waiting.forEach(done => done(null)); waiting.clear()
  })
}

// The voice and ears are big. After three quiet minutes they are let go.
let rest = null
const ask = message => new Promise(done => {
  clearTimeout(rest)
  rest = setTimeout(() => { if (!waiting.size) worker?.kill() }, 3 * 60000)
  if (!worker) start()
  const id = ++count
  waiting.set(id, done)
  worker.postMessage({ ...message, id, folder: folder() })
})

// Sound from the mic is turned into words here, on this laptop. It is never saved or sent anywhere.
ipcMain.handle('hear', async (_, samples) => {
  if (!(samples instanceof Float32Array) || samples.length > 16000 * 15 || !fs.existsSync(path.join(folder(), 'ears-encoder.onnx'))) return null
  return (await ask({ samples }))?.heard ?? null
})

// null means "no voice here", and the window falls back to a Windows voice
ipcMain.handle('speak', (_, text, speed) => {
  if (!fs.existsSync(path.join(folder(), 'voice.onnx'))) return null
  return ask({ text: String(text).slice(0, 400), speed: speed >= 0.6 && speed <= 1.6 ? speed : 1 })
})
