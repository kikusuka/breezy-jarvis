// The full log: everything said and done, on this laptop only. The newest part is plain text;
// older parts are zipped and only unpacked when you open it. Only a click can delete it.
const fs = require('node:fs')
const path = require('node:path')
const zlib = require('node:zlib')

const secret = /\b(password|passcode|pin|otp|cvv)\b/i
// A message that is only a code, or names one
const loneCode = /^\W*(\d[ -]?){4,8}\W*$|\bcode\b\D{0,12}\d{4,8}\b/i
const keys = /AIza[\w-]{20,}|sk-[\w-]{16,}|gsk_\w{16,}/g

function clean (text) {
  const one = String(text).replace(/\r?\n/g, ' ⏎ ')
  return secret.test(one) || loneCode.test(one) || /(\d[ -]?){12}/.test(one) ? '(private, not saved)' : one.replace(keys, '(key hidden)')
}

function createJournal (dir, { part = 512 * 1024, cap = 5 * 1024 * 1024 } = {}) {
  const live = path.join(dir, 'journal.txt')
  const old = () => fs.readdirSync(dir).filter(f => /^journal-\d+\.gz$/.test(f)).sort().map(f => path.join(dir, f))
  function add (kind, text, now = new Date()) {
    try {
      const stamp = new Date(now - now.getTimezoneOffset() * 60000).toISOString().slice(0, 19).replace('T', ' ')
      fs.appendFileSync(live, `${stamp}  ${kind}  ${clean(text)}\n`)
      if (fs.statSync(live).size < part) return
      let n = now.getTime()
      const name = () => path.join(dir, `journal-${String(n).padStart(15, '0')}.gz`)
      while (fs.existsSync(name())) n++
      fs.writeFileSync(name(), zlib.gzipSync(fs.readFileSync(live)))
      fs.rmSync(live)
      let total = old().reduce((sum, f) => sum + fs.statSync(f).size, 0)
      for (const f of old()) {
        if (total <= cap) break
        total -= fs.statSync(f).size
        fs.rmSync(f)
      }
    } catch (e) { console.error(e) } // a full disk mustn't stop Breezy
  }
  const all = () => old().map(f => zlib.gunzipSync(fs.readFileSync(f)).toString()).join('') +
    (fs.existsSync(live) ? fs.readFileSync(live, 'utf8') : '')
  function clear () {
    for (const f of [...old(), live]) fs.rmSync(f, { force: true })
    add('LOG', 'You deleted the log')
  }
  return { add, all, clear }
}

module.exports = { createJournal, clean }
