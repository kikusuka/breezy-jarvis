// Looks for things that are probably safe to clear. It only reads; you decide.
const fs = require('fs')
const path = require('path')
const crypto = require('crypto')

const hash = file => new Promise((done, fail) => {
  const h = crypto.createHash('sha256')
  fs.createReadStream(file).on('error', fail).on('data', d => h.update(d)).on('end', () => done(h.digest('hex')))
})

async function findJunk (roots, downloads, now = Date.now()) {
  const files = []
  const queue = roots.map(dir => ({ dir, depth: 0 }))
  while (queue.length && files.length < 20000) {
    const { dir, depth } = queue.shift()
    let entries
    try { entries = await fs.promises.readdir(dir, { withFileTypes: true }) } catch { continue }
    if (entries.some(e => e.name === '.git' || e.name === 'package.json')) continue // leave code projects alone
    for (const e of entries) {
      if (e.name.startsWith('.') || e.name === 'node_modules' || e.name === 'desktop.ini') continue
      const full = path.join(dir, e.name)
      if (e.isDirectory()) { if (depth < 4) queue.push({ dir: full, depth: depth + 1 }) } else if (e.isFile()) {
        try {
          const s = await fs.promises.stat(full)
          files.push({ name: e.name, path: full, size: s.size, changed: s.mtimeMs })
        } catch {}
      }
    }
  }
  const junk = files.filter(f => path.dirname(f.path) === downloads && /\.(exe|msi|apk|iso)$/i.test(f.name) && now - f.changed > 30 * 86400000)
    .map(f => ({ ...f, why: 'old installer' }))
  // Same size first, then same contents. The oldest one is always kept.
  const sizes = new Map()
  for (const f of files) if (f.size > 100 * 1024 && f.size < 500 * 1024 ** 2) sizes.set(f.size, [...(sizes.get(f.size) || []), f])
  for (const group of sizes.values()) {
    if (group.length < 2 || junk.length >= 40) continue
    const seen = new Set()
    for (const f of group.sort((a, b) => a.changed - b.changed || a.path.length - b.path.length)) {
      let h
      try { h = await hash(f.path) } catch { continue }
      if (!seen.has(h)) seen.add(h)
      else if (!junk.some(j => j.path === f.path)) junk.push({ ...f, why: 'extra copy' })
    }
  }
  const big = files.filter(f => f.size >= 500 * 1024 ** 2).sort((a, b) => b.size - a.size).slice(0, 5)
  return { junk: junk.slice(0, 40), big }
}

module.exports = { findJunk }
