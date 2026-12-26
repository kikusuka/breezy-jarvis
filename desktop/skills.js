// Things Breezy can do on the laptop itself. No Electron in here, so it can all be tested.
const fs = require('fs')
const os = require('os')
const path = require('path')

// Only these open with one click; anything else is just shown in its folder
const safeToOpen = /\.(pdf|docx?|xlsx?|pptx?|txt|md|csv|png|jpe?g|gif|webp|mp3|wav|mp4|mkv)$/i
const tooSecret = text => /password|passcode|\bpin\b|\botp\b|\bcvv\b|(\d[ -]?){12,}/i.test(text)

async function findFiles (words, roots, limit = 8) {
  const wanted = words.toLowerCase().split(/\s+/).filter(Boolean)
  const found = []
  const queue = roots.map(dir => ({ dir, depth: 0 }))
  let seen = 0
  while (queue.length && seen < 30000) {
    const { dir, depth } = queue.shift()
    let entries
    try { entries = await fs.promises.readdir(dir, { withFileTypes: true }) } catch { continue }
    for (const e of entries) {
      seen++
      if (e.name.startsWith('.') || e.name === 'node_modules') continue
      const full = path.join(dir, e.name)
      if (e.isDirectory()) { if (depth < 5) queue.push({ dir: full, depth: depth + 1 }) } else if (e.isFile() && wanted.every(w => e.name.toLowerCase().includes(w))) {
        try { found.push({ name: e.name, path: full, changed: (await fs.promises.stat(full)).mtimeMs }) } catch {}
      }
    }
  }
  return found.sort((a, b) => b.changed - a.changed).slice(0, limit)
}

async function health () {
  const gb = n => (n / 1024 ** 3).toFixed(1)
  const hours = os.uptime() / 3600
  let text = `${gb(os.freemem())} of ${gb(os.totalmem())} GB memory is free`
  try {
    const disk = await fs.promises.statfs(os.homedir())
    text += `, ${gb(disk.bavail * disk.bsize)} GB of storage is free`
  } catch {}
  return text + `, and it has been on for ${hours < 1 ? 'under an hour' : Math.round(hours) + ' hours'}.`
}

class Memory {
  constructor (file) { this.file = file }
  all () { try { return JSON.parse(fs.readFileSync(this.file, 'utf8')) } catch { return [] } }
  save (notes) { fs.writeFileSync(this.file, JSON.stringify(notes)) }
  add (note) {
    if (tooSecret(note)) return "I don't keep passwords or card numbers."
    this.save([...this.all().filter(n => n !== note), note].slice(-200))
    return "I'll remember that."
  }

  forget (words) {
    const notes = this.all()
    const matches = notes.filter(n => n.toLowerCase().includes(words.toLowerCase()))
    if (matches.length !== 1) return matches.length ? `That matches ${matches.length} notes. Be a bit more exact.` : "I don't have that."
    this.save(notes.filter(n => n !== matches[0]))
    return 'Forgotten.'
  }

  list () {
    const notes = this.all()
    return notes.length ? 'You asked me to remember:\n• ' + notes.slice(-10).join('\n• ') : "You haven't asked me to remember anything yet."
  }
}

module.exports = { findFiles, health, Memory, safeToOpen, tooSecret }
