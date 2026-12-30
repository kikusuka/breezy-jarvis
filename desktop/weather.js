// The sky shows how the laptop is doing. It only reads; it never changes anything.
const fs = require('fs')
const os = require('os')

/** Why it's stormy, or an empty list for clear skies. */
function reasons ({ cpu, memory, disk }) {
  return [
    cpu > 0.85 && 'the processor is very busy',
    memory > 0.9 && 'memory is nearly full',
    disk < 0.05 && 'the disk is nearly full'
  ].filter(Boolean)
}

/** Each call measures since the last one. A short spike is not a storm: busy has to last two looks. */
function station (folder) {
  const ticks = () => os.cpus().reduce((t, c) => {
    const all = Object.values(c.times).reduce((a, b) => a + b, 0)
    return { idle: t.idle + c.times.idle, all: t.all + all }
  }, { idle: 0, all: 0 })
  let last = ticks()
  let before = []
  return async () => {
    const now = ticks()
    const cpu = 1 - (now.idle - last.idle) / Math.max(1, now.all - last.all)
    last = now
    let disk = 1
    try { const s = await fs.promises.statfs(folder); disk = s.bavail / s.blocks } catch {}
    const found = reasons({ cpu, memory: 1 - os.freemem() / os.totalmem(), disk })
    const lasting = found.filter(r => r.includes('disk') || before.includes(r))
    before = found
    return lasting
  }
}

module.exports = { reasons, station }
