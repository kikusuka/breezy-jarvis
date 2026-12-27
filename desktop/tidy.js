// Moving and choosing files. Nothing here deletes anything for good.
const fs = require('fs')
const path = require('path')

const kinds = {
  Pictures: /\.(png|jpe?g|gif|webp|heic|bmp|svg)$/i,
  Videos: /\.(mp4|mkv|mov|avi|webm)$/i,
  Music: /\.(mp3|wav|flac|m4a|ogg)$/i,
  Documents: /\.(pdf|docx?|xlsx?|pptx?|txt|md|csv|odt|rtf|epub)$/i,
  Zips: /\.(zip|rar|7z|tar|gz)$/i,
  Installers: /\.(exe|msi|apk|iso)$/i
}

const free = target => {
  const { dir, name, ext } = path.parse(target)
  let out = target
  for (let n = 2; fs.existsSync(out); n++) out = path.join(dir, `${name} (${n})${ext}`)
  return out
}

/** Which loose files in this one folder would move where. Folders and shortcuts stay. */
function plan (folder) {
  return fs.readdirSync(folder, { withFileTypes: true }).flatMap(e => {
    const kind = Object.keys(kinds).find(k => kinds[k].test(e.name))
    if (!e.isFile() || !kind || e.name.startsWith('.')) return []
    return [{ name: e.name, kind, from: path.join(folder, e.name), to: path.join(folder, kind, e.name) }]
  })
}

/** Moves files without ever overwriting. Returns what moved, so it can be undone. */
function move (moves) {
  const done = []
  for (const { from, to } of moves) {
    try {
      fs.mkdirSync(path.dirname(to), { recursive: true })
      const target = free(to)
      fs.renameSync(from, target)
      done.push({ from, to: target })
    } catch {} // open in another program, or already gone
  }
  return done
}

const undo = done => move(done.map(m => ({ from: m.to, to: m.from })))

/** Files whose names match what was asked. Refuses vague requests like "everything". */
async function matching (words, roots, limit = 40) {
  const wanted = words.toLowerCase().replace(/\b(all|my|the|old|files?|from|in)\b/g, ' ').split(/\s+/).filter(Boolean)
    .map(w => w.replace(/(screenshot|photo|video|song|installer|zip|picture|document)s$/, '$1'))
  const byKind = { photo: 'Pictures', picture: 'Pictures', video: 'Videos', song: 'Music', installer: 'Installers', zip: 'Zips', document: 'Documents' }
  if (!wanted.length || wanted.some(w => w === 'everything' || w.replace(/[^\p{L}\p{N}]/gu, '').length < 3)) return null
  const found = []
  const queue = roots.map(dir => ({ dir, depth: 0 }))
  while (queue.length && found.length <= limit) {
    const { dir, depth } = queue.shift()
    let entries
    try { entries = await fs.promises.readdir(dir, { withFileTypes: true }) } catch { continue }
    if (entries.some(e => e.name === '.git' || e.name === 'package.json')) continue // leave code projects alone
    for (const e of entries) {
      if (e.name.startsWith('.') || e.name === 'node_modules' || e.name === 'desktop.ini') continue
      const full = path.join(dir, e.name)
      if (e.isDirectory()) { if (depth < 4) queue.push({ dir: full, depth: depth + 1 }) } else if (e.isFile() && wanted.every(w => byKind[w] ? kinds[byKind[w]].test(e.name) : e.name.toLowerCase().includes(w))) found.push({ name: e.name, path: full })
    }
  }
  return found
}

module.exports = { plan, move, undo, matching }
