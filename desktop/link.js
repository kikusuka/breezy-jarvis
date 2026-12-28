// The phone link. No server on the internet: the phone talks to this laptop over your own Wi-Fi.
// A QR code only starts a pairing. Nothing is trusted until you press Allow on the laptop.
const crypto = require('crypto')
const net = require('net')
const os = require('os')

const b64 = data => data.toString('base64')
const sha = (...parts) => parts.reduce((h, p) => h.update(p), crypto.createHash('sha256')).digest()

function seal (key, value, label) {
  const iv = crypto.randomBytes(12)
  const cipher = crypto.createCipheriv('aes-256-gcm', key, iv)
  cipher.setAAD(Buffer.from(label))
  return b64(Buffer.concat([iv, cipher.update(JSON.stringify(value), 'utf8'), cipher.final(), cipher.getAuthTag()]))
}

function open (key, box, label) {
  const data = Buffer.from(String(box), 'base64')
  const decipher = crypto.createDecipheriv('aes-256-gcm', key, data.subarray(0, 12), { authTagLength: 16 })
  decipher.setAAD(Buffer.from(label))
  decipher.setAuthTag(data.subarray(-16))
  return JSON.parse(Buffer.concat([decipher.update(data.subarray(12, -16)), decipher.final()]).toString('utf8'))
}

/** Only addresses from a home network, never the open internet. */
const local = address => /^(::ffff:)?(127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|169\.254\.)/.test(address || '') || address === '::1'
const addresses = () => Object.values(os.networkInterfaces()).flat().filter(a => a.family === 'IPv4' && !a.internal && local(a.address))  .map(a => a.address).sort((a, b) => b.startsWith('192.168.') - a.startsWith('192.168.')) // home Wi-Fi before virtual adapters

/**
 * saved: () => Buffer key of the paired phone, or null
 * approve: (name, code) => Promise<boolean>, asks the person at the laptop
 * keep: (key, name) stores it. handle: (request) => Promise<reply>
 */
function createLink ({ saved, approve, keep, handle, reached = () => {}, now = Date.now }) {
  let offer = null
  let busy = false
  const seen = new Map()

  function startPairing () {
    offer = { secret: crypto.randomBytes(32), until: now() + 120000 }
    return offer.secret.toString('base64url')
  }

  async function pair (message) {
    const current = offer
    if (!current || now() > current.until || busy) return null
    const phonePublic = Buffer.from(String(message.pub), 'base64')
    const hello = open(current.secret, message.box, 'pair' + message.pub) // throws unless they saw this QR
    offer = null // one QR, one try
    reached()
    busy = true
    const mine = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' })
    const shared = crypto.diffieHellman({ privateKey: mine.privateKey, publicKey: crypto.createPublicKey({ key: phonePublic, format: 'der', type: 'spki' }) })
    // Even someone who photographed the QR cannot work out this key
    const key = sha('breezy-link', shared, current.secret)
    const code = String(sha('breezy-code', key).readUInt32BE(0) % 1000000).padStart(6, '0')
    const pub = b64(mine.publicKey.export({ type: 'spki', format: 'der' }))
    const name = String(hello.name).replace(/[^\p{L}\p{N} _.-]/gu, '').slice(0, 30) || 'a phone'
    Promise.resolve(approve(name, code)).then(yes => { if (yes) keep(key, name) }).finally(() => { busy = false })
    return { pub, box: seal(current.secret, { ok: true }, 'paired' + pub) }
  }

  async function command (message) {
    const key = saved()
    if (!key) return null
    const request = open(key, message.box, 'req') // throws for anyone but the paired phone
    for (const [id, time] of seen) if (now() - time > 300000) seen.delete(id)
    // Old or repeated messages are thrown away, so a recording can't be played back
    if (!request.id || seen.has(request.id) || Math.abs(now() - request.time) > 120000) return null
    seen.set(request.id, now())
    return { box: seal(key, { ...await handle(request), id: request.id }, 'res') }
  }

  const server = net.createServer(socket => {
    if (!local(socket.remoteAddress)) return socket.destroy()
    socket.setTimeout(60000, () => socket.destroy())
    socket.on('error', () => {})
    let text = ''
    let done = false
    socket.on('data', async chunk => {
      text += chunk
      if (text.length > 20000) return socket.destroy()
      const end = text.indexOf('\n')
      if (end < 0 || done) return
      done = true
      try {
        const message = JSON.parse(text.slice(0, end))
        const reply = message.t === 'pair' ? await pair(message) : message.t === 'cmd' ? await command(message) : null
        if (reply) socket.end(JSON.stringify(reply) + '\n')
        else socket.destroy() // strangers learn nothing
      } catch { socket.destroy() }
    })
  })
  server.maxConnections = 8

  return { server, startPairing, cancelPairing: () => { offer = null } }
}

module.exports = { createLink, seal, open, local, addresses }
