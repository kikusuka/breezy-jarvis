const { app, BrowserWindow, ipcMain, shell, safeStorage, Menu, Tray, Notification, globalShortcut, nativeImage, net, screen, desktopCapturer, session, dialog } = require('electron')
const { AsyncLocalStorage } = require('async_hooks')
const { createJournal } = require('./journal')
const fs = require('fs')
const path = require('path')
const { execFile } = require('child_process')
const { parse, pickShortcut, repeatable } = require('./rules')
const { station } = require('./weather')
const { findJunk } = require('./checkup')
const { findFiles, health, Memory, safeToOpen } = require('./skills')
const tidy = require('./tidy')
const { connect, spares } = require('./keys')
require('./speak')
const pc = require('./pc')
const fixer = require('./fixer')
const { headlines } = require('./news')
const QRCode = require('qrcode')
const { createLink, addresses } = require('./link')
const PORT = 47615
// Old Intel graphics can leave animated things (Breezy, the clouds) unpainted
app.disableHardwareAcceleration()
const SITE = 'https://breezy-labs.wispbyte.org'

let window = null
let pop = null
let tray = null
let quitting = false
let results = [] // the last file search; the screen can only ask to open one of these
const memory = () => new Memory(path.join(app.getPath('userData'), 'memory.json'))

function summon () {
  window.show()
  window.focus()
  window.webContents.send('summoned')
}

function makePop () {
  pop = new BrowserWindow({
    width: 640, height: 480, show: false, frame: false, transparent: true, resizable: false,
    alwaysOnTop: true, skipTaskbar: true,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false }
  })
  pop.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))
  pop.webContents.on('will-navigate', e => e.preventDefault())
  pop.loadFile(path.join(__dirname, 'pop.html'))
  pop.on('blur', () => pop.hide())
  pop.on('hide', () => {
    pop.webContents.send('hidden')
    // a second window costs memory, so let it go after five quiet minutes
    clearTimeout(popRest)
    popRest = setTimeout(() => { pop?.destroy(); pop = null }, 5 * 60000)
  })
  pop.on('close', e => { if (!quitting) { e.preventDefault(); pop.hide() } })
}

let popRest = null
function togglePop () {
  if (pop?.isVisible()) return pop.hide()
  clearTimeout(popRest)
  if (pop) return showPop()
  makePop()
  pop.webContents.once('did-finish-load', showPop)
}

function showPop () {
  const { workArea: a } = screen.getDisplayNearestPoint(screen.getCursorScreenPoint())
  // Out of the way of what you're typing: the top right corner unless you choose otherwise
  const at = prefs().popAt
  const width = at === 'corner' ? 500 : 640
  pop.setBounds({
    x: Math.round(at === 'corner' ? a.x + a.width - width - 8 : a.x + (a.width - width) / 2),
    y: at === 'bottom' ? a.y + a.height - 490 : a.y + 8,
    width,
    height: 480
  })
  pop.show()
  pop.focus()
  pop.webContents.send('summoned')
}

ipcMain.handle('hide-pop', () => pop?.hide())
ipcMain.handle('open-full', () => { pop?.hide(); summon() })

function remindLater ({ ms, about }) {
  if (!(ms > 0 && ms <= 86400000)) return 'I can do timers up to 24 hours.'
  setTimeout(() => {
    new Notification({ title: 'Breezy', body: about }).show()
    window.webContents.send('notice', about)
    summon()
  }, ms)
  return "Set. Keep me running and I'll tell you."
}

const settingsFile = () => path.join(app.getPath('userData'), 'settings.json')
const load = () => { try { return JSON.parse(fs.readFileSync(settingsFile(), 'utf8')) } catch { return {} } }
const history = []
let journalFile
const journal = () => (journalFile ||= createJournal(app.getPath('userData')))
// The unpacked copy you read is removed again when Breezy closes
const readable = () => path.join(app.getPath('temp'), 'breezy-log.txt')
app.on('will-quit', () => { try { fs.rmSync(readable(), { force: true }) } catch {} })
ipcMain.handle('log-open', () => {
  fs.writeFileSync(readable(), journal().all().replace(/\n/g, '\r\n') || 'Nothing yet.')
  return shell.openPath(readable())
})
ipcMain.handle('log-delete', async () => {
  const { response } = await dialog.showMessageBox(window, { type: 'warning', message: "Delete the whole log? This can't be undone.", buttons: ['Keep it', 'Delete'], defaultId: 0, cancelId: 0 })
  if (response !== 1) return false
  journal().clear()
  fs.rmSync(readable(), { force: true })
  return true
})

const instructions = 'You are Breezy, a calm, warm assistant on a laptop. Answer briefly. ' +
  'If the person wants something done on the laptop, reply with only one line starting "DO: " followed by one of: ' +
  'open <app or site>; play <song or video>; search for <words>; find my file <name>; organise <desktop|downloads|documents>; ' +
  'delete <words in the file names>; undo; volume up; volume down; mute; pause; next song; set brightness <number>; screenshot; lock; shut down; restart; close <app>; open <downloads|documents|pictures>; fix my laptop; fix my internet; clean temp files; empty recycle bin; startup apps; set a timer for <n> <seconds|minutes|hours>; how is my laptop; world news; check my files. ' +
  'Otherwise just answer. You cannot do anything else on the computer, so never claim that you did.'

// Built-in Windows programs that have no Start menu shortcut to find
const builtIn = { notepad: 'notepad.exe', calculator: 'calc.exe', paint: 'mspaint.exe', 'file explorer': 'explorer.exe', files: 'explorer.exe' }

function shortcuts () {
  const roots = [process.env.ProgramData, process.env.APPDATA].filter(Boolean)
    .map(r => path.join(r, 'Microsoft', 'Windows', 'Start Menu', 'Programs'))
  const found = []
  const walk = dir => {
    let entries = []
    try { entries = fs.readdirSync(dir, { withFileTypes: true }) } catch { return }
    for (const e of entries) {
      const full = path.join(dir, e.name)
      if (e.isDirectory()) walk(full)
      else if (e.name.toLowerCase().endsWith('.lnk')) found.push({ name: e.name.slice(0, -4), path: full })
    }
  }
  roots.forEach(walk)
  return found
}

async function openApp (command) {
  const { name, url } = command
  if (process.platform === 'win32') {
    if (Object.hasOwn(builtIn, name)) {
      execFile(builtIn[name], () => {})
      return `Opening ${name}.`
    }
    const match = pickShortcut(name, shortcuts())
    if (match && !(await shell.openPath(match.path))) return `Opening ${match.name}.`
  }
  if (url) {
    await shell.openExternal(url)
    return `Opening ${name}.`
  }
  return `I couldn't find an app called ${name}.`
}

async function chat (said) {
  const s = load()
  if (!s.url || !s.model || !s.key) return 'Add your AI key in settings, then we can chat.'
  const key = safeStorage.decryptString(Buffer.from(s.key, 'base64'))
  history.push({ role: 'user', content: said })
  history.splice(0, Math.max(0, history.length - 12))
  const unanswered = () => { if (history.at(-1)?.role === 'user') history.pop() }
  try {
    const note = (model, started, result) => journal().add('AI', `${new URL(s.url).host} ${model}, ${Math.round((Date.now() - started) / 1000)}s, ${result}`)
    const post = model => net.fetch(s.url + '/chat/completions', {
      method: 'POST',
      redirect: 'error', // never send the key anywhere else
      signal: AbortSignal.timeout(45000),
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key },
      body: JSON.stringify({ model, messages: [{ role: 'system', content: instructions }, ...history] })
    })
    const send = async model => {
      const started = Date.now()
      try {
        const got = await post(model)
        note(model, started, 'answer ' + got.status)
        return got
      } catch (e) {
        note(model, started, 'failed: ' + e.name)
        throw e
      }
    }
    let reply = await send(s.model)
    // Only a service we recognise, at its own address, gets the key for a second try
    if ([404, 429, 500, 503].includes(reply.status)) {
      for (const model of await spares(key, s.model, (u, o) => u.startsWith(s.url + '/') ? net.fetch(u, o) : Promise.reject(new Error('other address')))) {
        const next = await send(model)
        if (next.ok) { reply = next; store({ model }); break }
      }
    }
    if (!reply.ok) {
      unanswered()
      const why = (await reply.text()).match(/"message"\s*:\s*"([^"]{1,200})/)
      return `Your AI service said no (error ${reply.status}${why ? ': ' + why[1].split(key).join('your key') : ''}).`
    }
    const text = (await reply.json()).choices[0].message.content.trim()
    history.push({ role: 'assistant', content: text })
    return text
  } catch (e) {
    unanswered()
    if (e.name === 'TimeoutError') return 'Your AI service took too long to answer. Try again.'
    const why = String(e.cause?.code || e.message).split(key).join('your key').slice(0, 120)
    return `I couldn't reach ${new URL(s.url).host} (${why}). Check your internet, or paste your key again in settings.`
  }
}

// A change to files waits here until you press yes. The AI has no way to press it.
// Where a request came from travels with it, so two at once can't borrow each other's rights
const origin = new AsyncLocalStorage()
const who = () => origin.getStore() || 'laptop'
const waiting = { laptop: null, phone: null } // one yes/no question each
let asked = 0

const ask = (kind, items, text, lines) => {
  waiting[who()] = { id: ++asked, kind, items }
  return { text, list: lines, confirm: asked }
}

ipcMain.handle('confirm', (_, id, yes) => logged('YOU', id, yes))

async function logged (who, id, yes) {
  journal().add(who, yes ? 'pressed yes' : 'pressed no')
  const reply = await confirmJob(id, yes)
  journal().add('BREEZY', reply.text)
  return reply
}

async function confirmJob (id, yes) {
  const job = waiting[who()]
  if (!job || job.id !== id) return { text: 'That request is no longer waiting.' }
  waiting[who()] = null
  if (!yes) return { text: "Okay, I didn't touch anything." }
  if (job.kind === 'organise') {
    store({ lastTidy: tidy.move(job.items) })
    return { text: `Done, I moved ${load().lastTidy.length} of ${job.items.length} files. Say "undo" to put them back.` }
  }
  if (job.kind === 'temp') {
    const { count, bytes } = await fixer.remove(job.items)
    return { text: `Cleared ${count} old temporary files, ${(bytes / 1024 ** 3).toFixed(1)} GB. Anything in use was left alone.` }
  }
  if (job.kind === 'service') {
    const what = job.items[0]
    try {
      await fixer.restartService(what)
      return { text: `Restarted ${what === 'sound' ? 'the sound system' : 'Bluetooth'}. Try it now.`, suggest: [`open ${what} settings`] }
    } catch { return { text: "I couldn't restart it, or you said no to Windows.", suggest: [`open ${what} settings`] } }
  }
  if (job.kind === 'bin') {
    try { await fixer.emptyBin(); return { text: 'The Recycle Bin is empty.' } } catch { return { text: "I couldn't empty it. It may already be empty." } }
  }
  if (job.kind === 'close' || job.kind === 'power') {
    try {
      if (job.kind === 'power') {
        await pc.shutdown(job.items[0] === 'restart')
        return { text: 'Okay, in one minute. Say "cancel shutdown" to stop it.' }
      }
      for (const name of job.items) await pc.close(name)
      return { text: `I asked ${job.items.join(', ')} to close. If something is unsaved, it will ask you.` }
    } catch { return { text: "Windows didn't let me do that." } }
  }
  let gone = 0
  for (const file of job.items) {
    try { await shell.trashItem(file.path); gone++ } catch {}
  }
  return { text: `I moved ${gone} of ${job.items.length} files to the Recycle Bin. You can restore them from there.` }
}

async function mend ({ action, page }) {
  if (process.platform !== 'win32') return { text: 'I can only do that on Windows.' }
  if (action === 'diagnose') return fixer.diagnose()
  if (action === 'internet') return fixer.fixInternet()
  if (action === 'page') { await shell.openExternal(fixer.pages[page]); return { text: `Opening ${page} settings.` } }
  if (action === 'temp') {
    const files = await fixer.oldTemp()
    if (!files.length) return { text: 'There are no old temporary files to clear.' }
    const size = (files.reduce((n, f) => n + f.size, 0) / 1024 ** 3).toFixed(1)
    return ask('temp', files, `Permanently delete ${files.length} temporary files older than two days (${size} GB)?`, ['Only your temporary folder. Your own files are not in it.'])
  }
  if (action === 'sound' || action === 'bluetooth') return ask('service', [action], `Restart ${action === 'sound' ? 'the sound system' : 'Bluetooth'}? It cuts out for a few seconds.`, ['Windows will ask you to allow it.'])
  return ask('bin', [], 'Empty the Recycle Bin? Those files are gone for good.', ['This cannot be undone.'])
}

async function control ({ action, level, name, folder }) {
  if (action === 'folder') { await shell.openPath(app.getPath(folder)); return { text: `Opening ${folder}.` } }
  if (action === 'screenshot') {
    const showing = [window, pop].filter(w => w?.isVisible())
    showing.forEach(w => w.hide())
    await new Promise(done => setTimeout(done, 400))
    const { size, scaleFactor, id } = screen.getDisplayNearestPoint(screen.getCursorScreenPoint())
    const sources = await desktopCapturer.getSources({ types: ['screen'], thumbnailSize: { width: size.width * scaleFactor, height: size.height * scaleFactor } })
    const shot = sources.find(s => s.display_id === String(id)) || sources[0]
    showing.forEach(w => w.show())
    const file = path.join(app.getPath('pictures'), `Breezy screenshot ${new Date().toISOString().slice(0, 19).replace(/[T:]/g, '-')}.png`)
    fs.writeFileSync(file, shot.thumbnail.toPNG())
    shell.showItemInFolder(file)
    return { text: 'Saved a screenshot in your Pictures.' }
  }
  if (process.platform !== 'win32') return { text: 'I can only do that on Windows.' }
  try {
    if (action === 'close') {
      const found = pc.programs(await pc.running(), name)
      if (!found.length) return { text: `I don't see ${name} running.` }
      return ask('close', found, `Close ${found.join(', ')}?`, found)
    }
    if (action === 'shutdown' || action === 'restart') return ask('power', [action], `Should I ${action === 'restart' ? 'restart' : 'shut down'} your laptop?`, ['Save your work first.'])
    if (action === 'lock') await pc.lock()
    else if (action === 'brightness') await pc.brightness(level)
    else if (action === 'cancel') await pc.cancelShutdown()
    else await pc.media(action)
    return { text: action === 'cancel' ? 'Cancelled.' : 'Done.' }
  } catch (e) {
    console.error(e)
    return { text: action === 'brightness' && !e.killed ? "This screen doesn't let me change its brightness." : action === 'cancel' && !e.killed ? 'There was nothing to cancel.' : pc.reason(e) }
  }
}

async function run (command, text) {
  if (who() === 'phone' && risky(command) && !load().phoneMayRisk) {
    return { text: 'Deleting, moving files, closing apps and shutting down are off for your phone. You can allow them in Breezy on the laptop.' }
  }
  switch (command.type) {
    case 'say': return { text: command.say }
    case 'url': await shell.openExternal(command.url); return { text: command.say }
    case 'app': return { text: await openApp(command) }
    case 'timer': return { text: remindLater(command) }
    case 'pc': return control(command)
    case 'fix': return mend(command)
    case 'organise': {
      const moves = tidy.plan(app.getPath(command.folder))
      if (!moves.length) return { text: `Your ${command.folder} is already tidy.` }
      return ask('organise', moves, `I can sort ${moves.length} files in ${command.folder} into folders. Should I?`, moves.map(f => `${f.name}  →  ${f.kind}`))
    }
    case 'undo': {
      const lastTidy = load().lastTidy || []
      if (!lastTidy.length) return { text: 'There is nothing I can undo. Deleted files are in the Recycle Bin.' }
      const back = tidy.undo(lastTidy)
      store({ lastTidy: [] })
      return { text: `I put ${back.length} files back.` }
    }
    case 'trash': {
      const found = await tidy.matching(command.words, ['desktop', 'documents', 'downloads'].map(n => app.getPath(n)))
      if (!found) return { text: 'Which files? Tell me part of the name, like "delete screenshots". I won\'t delete everything.' }
      if (!found.length) return { text: `I found nothing matching ${command.words}.` }
      if (found.length > 40) return { text: 'That matches more than 40 files. Be a bit more exact so you can check the list.' }
      return ask('trash', found, `Move ${found.length === 1 ? 'this file' : `these ${found.length} files`} to the Recycle Bin?`, found.map(f => f.path.replace(app.getPath('home'), '~')))
    }
    case 'health': return { text: 'Your laptop: ' + await health() }
    case 'remember': return { text: memory().add(command.note) }
    case 'recall': return { text: memory().list() }
    case 'forget': return { text: memory().forget(command.words) }
    case 'briefing': {
      const now = new Date()
      const hello = now.getHours() < 12 ? 'Good morning.' : now.getHours() < 17 ? 'Good afternoon.' : 'Good evening.'
      const day = now.toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long' })
      return { text: `${hello} It's ${day}.\nYour laptop: ${await health()}\n${memory().list()}` }
    }
    case 'routine': {
      const list = load().routines || []
      if (list.length >= 20) return { text: 'That\'s 20 routines already. Say "delete routines" first.' }
      store({ routines: [...list, { hour: command.hour, minute: command.minute, words: command.words }] })
      return { text: `Okay. Every day at ${clock(command)}: ${command.words}. I only do it while I'm running and the laptop is awake.` }
    }
    case 'routines': {
      if (command.clear) { store({ routines: [] }); return { text: 'All routines are gone.' } }
      return { text: (load().routines || []).map(r => `${clock(r)}  ${r.words}`).join('\n') || 'No routines yet.' }
    }
    case 'checkup': {
      const found = await findJunk(['desktop', 'documents', 'downloads'].map(n => app.getPath(n)), app.getPath('downloads'))
      const show = f => f.path.replace(app.getPath('home'), '~')
      const big = found.big.length ? '\nBig files, which I will not touch:\n' + found.big.map(f => `${(f.size / 1024 ** 3).toFixed(1)} GB  ${show(f)}`).join('\n') : ''
      if (!found.junk.length) return { text: 'I found no old installers or duplicate copies.' + big }
      return ask('trash', found.junk, `I found ${found.junk.length} old installers or extra copies. Move them to the Recycle Bin?${big}`, found.junk.map(f => `${f.why}: ${show(f)}`))
    }
    case 'news': {
      const news = await headlines((url, options) => net.fetch(url, options))
      return news.length
        ? { text: "Here's what's happening.\n" + news.map(n => '• ' + n.text).join('\n'), news }
        : { text: "I couldn't get the headlines. Check your internet and try again." }
    }
    case 'files': {
      results = await findFiles(command.words, ['desktop', 'documents', 'downloads', 'pictures', 'videos', 'music'].map(n => app.getPath(n)))
      return results.length
        ? { text: 'Here is what I found. Click one.', files: results.map(f => f.name) }
        : { text: `Nothing called ${command.words} in Desktop, Documents, Downloads, Pictures, Videos or Music.` }
    }
    default: return { text: await chat(text) }
  }
}

const aiMay = ['app', 'url', 'timer', 'files', 'organise', 'trash', 'undo', 'health', 'pc', 'fix', 'news', 'checkup']

async function answer (said, from = 'YOU') {
  journal().add(from, said)
  let reply
  try { reply = await handle(said) } catch (e) {
    console.error(e)
    journal().add('ERROR', e.message)
    reply = { text: "Something went wrong there. Try again." }
  }
  const lines = (reply.list || reply.files || []).map(l => typeof l === 'string' ? l : JSON.stringify(l))
  journal().add('BREEZY', [reply.text, ...lines].join('\n'))
  return reply
}

async function handle (said) {
  const text = String(said).slice(0, 2000)
  waiting[who()] = null
  const reply = await run(parse(text), text)
  const wanted = /^DO:\s*(.+)$/.exec(reply.text)
  if (!wanted) return reply
  const command = parse(wanted[1].slice(0, 200))
  return aiMay.includes(command.type) ? run(command, '') : { text: "I can't do that one yet." }
}
ipcMain.handle('say', (_, said) => answer(said))

// ---- the paired phone ----
const phoneKey = () => {
  const s = load()
  try { return s.phoneKey ? Buffer.from(safeStorage.decryptString(Buffer.from(s.phoneKey, 'base64')), 'base64') : null } catch { return null }
}

// Things that can lose work need their own switch, which only the laptop can flip
const risky = c => c && ['trash', 'organise', 'undo', 'checkup'].includes(c.type) || (c?.type === 'fix' && ['temp', 'bin', 'sound', 'bluetooth'].includes(c.action)) || (c?.type === 'pc' && ['close', 'shutdown', 'restart'].includes(c.action))
const phoneAsked = request => origin.run('phone', () => fromThePhone(request))

async function fromThePhone (request) {
  if (request.kind === 'confirm') {
    if (!load().phoneMayRisk) return { text: 'Turn that on in Breezy on your laptop first.' }
    return logged('PHONE', request.confirm, request.yes === true)
  }
  const said = String(request.text || '').slice(0, 500)
  new Notification({ title: 'Breezy: your phone asked', body: said.slice(0, 120) }).show()
  const reply = await answer(said, 'PHONE')
  window.webContents.send('notice', `From your phone: “${said}”\n${reply.text}`)
  return { text: reply.text, list: (reply.list || reply.files || []).slice(0, 40), confirm: reply.confirm }
}

const link = createLink({
  reached: () => window.webContents.send('pair-status', 'A phone reached this laptop. Check the number…'),
  saved: phoneKey,
  loadSeen: () => load().seen || [],
  keepSeen: seen => store({ seen }),
  handle: phoneAsked,
  approve: async (name, code) => {
    summon()
    window.webContents.send('pair-done')
    const { response } = await dialog.showMessageBox(window, {
      type: 'warning',
      title: 'Allow this phone?',
      message: `Let “${name}” control this laptop?`,
      detail: `Your phone should be showing the number ${code}.\n\nOnly press Allow if it matches and this is your own phone.`,
      buttons: ['Cancel', 'Allow'],
      defaultId: 0,
      cancelId: 0
    })
    return response === 1
  },
  keep: (key, name) => {
    store({ phoneKey: safeStorage.encryptString(key.toString('base64')).toString('base64'), phoneName: name, phoneMayRisk: false })
    window.webContents.send('notice', `✓ ${name} is paired. Try saying “volume up on my laptop” on it.`)
    window.webContents.send('paired')
  }
})

let listening = false
function listenForPhone () {
  if (listening) return Promise.resolve(true)
  return new Promise(done => {
    link.server.once('error', () => done(false))
    link.server.listen(PORT, '0.0.0.0', () => { listening = true; done(true) })
  })
}

ipcMain.handle('phone', () => ({ name: phoneKey() ? load().phoneName : '', mayRisk: !!load().phoneMayRisk }))
ipcMain.handle('phone-risk', (_, on) => store({ phoneMayRisk: on === true }))
ipcMain.handle('phone-forget', () => {
  store({ phoneKey: null, phoneName: '', phoneMayRisk: false })
  link.cancelPairing()
  link.server.close()
  listening = false
})
ipcMain.handle('phone-pair', async () => {
  if (!safeStorage.isEncryptionAvailable()) return { problem: "This computer can't store the phone's key safely." }
  const where = addresses()
  if (!where.length) return { problem: 'Connect this laptop to your Wi-Fi first.' }
  if (!await listenForPhone()) return { problem: "I couldn't open the connection. Close other copies of Breezy." }
  const code = `breezy-pair:1:${where.slice(0, 4).join(',')}:${PORT}:${link.startPairing()}`
  return { image: await QRCode.toDataURL(code, { margin: 2, width: 260 }) }
})
ipcMain.handle('phone-firewall', async () => {
  if (process.platform !== 'win32') return 'This is only needed on Windows.'
  try { await fixer.openFirewall(process.execPath, PORT); return '' } catch { return "Nothing was changed. Press it again and say Yes to Windows, using an administrator account." }
})
ipcMain.handle('phone-stop', () => link.cancelPairing())
ipcMain.handle('site', () => shell.openExternal(SITE))

ipcMain.handle('open-result', async (_, index, name) => {
  const file = results[index]
  if (!file || file.name !== name) return
  if (safeToOpen.test(file.name)) await shell.openPath(file.path)
  else shell.showItemInFolder(file.path)
})

ipcMain.handle('settings', () => { const s = load(); return { url: s.url || '', model: s.model || '', hasKey: !!s.key } })

ipcMain.handle('save', async (_, { url, model, key }) => {
  url = String(url).trim().replace(/\/+$/, '')
  key = String(key).trim()
  if (key && !url) {
    const found = await connect(key, (u, o) => net.fetch(u, o))
    if (found.problem) return found.problem
    url = found.url
    model = found.model
  }
  if (!url.startsWith('https://')) return 'The address must start with https://'
  if (!safeStorage.isEncryptionAvailable()) return "This computer can't store the key safely."
  const old = load()
  // A saved key is only ever kept for the address it was entered with
  const stored = key ? safeStorage.encryptString(String(key).trim()).toString('base64') : (old.url === url ? old.key : null)
  if (!stored) return 'Enter the key for this address.'
  store({ url, model: String(model).trim(), key: stored })
  return ''
})

const first = app.requestSingleInstanceLock()
if (!first) app.quit()

const shortcutChoices = ['CommandOrControl+Shift+B', 'Alt+Space', 'CommandOrControl+Shift+Space']
const prefs = () => {
  const s = load()
  return {
    name: s.name || '',
    sky: ['day', 'evening', 'night'].includes(s.sky) ? s.sky : 'auto',
    voice: s.voice || '',
    rate: s.rate >= 0.6 && s.rate <= 1.6 ? s.rate : 1,
    popAt: ['top', 'bottom'].includes(s.popAt) ? s.popAt : 'corner',
    shortcut: shortcutChoices.includes(s.shortcut) ? s.shortcut : shortcutChoices[0],
    startup: !!s.startup,
    speaking: s.speaking !== false
  }
}
const store = values => fs.writeFileSync(settingsFile(), JSON.stringify({ ...load(), ...values }))

const clock = r => `${r.hour}:${String(r.minute).padStart(2, '0')}`

// Daily routines, looked at every 20 seconds. Each is checked again before it runs.
const ran = new Set()
function runRoutines () {
  const now = new Date()
  for (const r of load().routines || []) {
    const key = `${now.toDateString()} ${r.hour}:${r.minute} ${r.words}`
    if (r.hour !== now.getHours() || r.minute !== now.getMinutes() || ran.has(key)) continue
    ran.add(key)
    const command = parse(r.words)
    if (!repeatable(command)) continue
    run(command, '').then(reply => {
      journal().add('ROUTINE', `${r.words} -> ${reply.text}`)
      new Notification({ title: 'Breezy routine', body: reply.text.slice(0, 200) }).show()
      window.webContents.send('notice', reply.text)
    })
  }
}

function useShortcut (keys) {
  globalShortcut.unregisterAll()
  return globalShortcut.register(keys, togglePop)
}

ipcMain.handle('prefs', () => prefs())
ipcMain.handle('set-speaking', (_, on) => store({ speaking: !!on }))
ipcMain.handle('set-prefs', (_, v) => {
  const old = prefs()
  store({
    name: String(v.name || '').replace(/[^\p{L} ]/gu, '').trim().slice(0, 30),
    sky: String(v.sky),
    voice: String(v.voice || '').slice(0, 200),
    rate: Number(v.rate),
    shortcut: String(v.shortcut),
    popAt: String(v.popAt),
    startup: !!v.startup
  })
  const now = prefs()
  if (now.startup !== old.startup && process.platform === 'win32') {
    // The portable app unpacks to a temporary folder, so point Windows at the file you downloaded
    app.setLoginItemSettings({ openAtLogin: now.startup, path: process.env.PORTABLE_EXECUTABLE_FILE || process.execPath })
  }
  return useShortcut(now.shortcut) ? '' : 'Another program already uses that shortcut. Pick a different one.'
})

app.whenReady().then(() => {
  if (!first) return
  Menu.setApplicationMenu(null)
  // Only Breezy's own pages may use the mic, and only the mic
  const ours = page => !!page && page.getURL().startsWith('file://')
  session.defaultSession.setPermissionRequestHandler((page, permission, answer, details) =>
    answer(ours(page) && permission === 'media' && !details.mediaTypes?.includes('video')))
  session.defaultSession.setPermissionCheckHandler((page, permission) => ours(page) && permission === 'media')
  window = new BrowserWindow({
    width: 1000,
    height: 700,
    minWidth: 420,
    minHeight: 520,
    backgroundColor: '#172440',
    icon: path.join(__dirname, 'images', 'wisp.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false }
  })
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))
  window.webContents.on('will-navigate', e => e.preventDefault())
  window.loadFile(path.join(__dirname, 'index.html'))

  // Closing tucks Breezy into the tray, so the shortcut and timers keep working
  window.on('close', e => {
    if (!quitting) { e.preventDefault(); window.hide() }
  })
  tray = new Tray(nativeImage.createFromPath(path.join(__dirname, 'images', 'icon.png')).resize({ width: 24, height: 24 }))
  tray.setToolTip('Breezy')
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: 'Open Breezy', click: summon },
    { label: 'Quit', click: () => app.quit() }
  ]))
  tray.on('click', summon)
  useShortcut(prefs().shortcut)
  if (phoneKey()) listenForPhone()
  require('fs').rmSync(readable(), { force: true }) // a copy left by a crash
  setInterval(runRoutines, 20000)
  const look = station(app.getPath('home'))
  setInterval(async () => window.webContents.send('weather', await look()), 15000)
})

app.on('before-quit', () => { quitting = true })
app.on('will-quit', () => { if (app.isReady()) globalShortcut.unregisterAll() })
app.on('window-all-closed', () => app.quit())

app.on('second-instance', () => { if (window) summon() })
