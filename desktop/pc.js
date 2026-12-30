// Controls for the laptop. Every command here is fixed text; only checked numbers ever get added.
const { execFile } = require('child_process')

const run = (file, args) => new Promise((done, fail) =>
  // A laptop that is out of memory can take a long while just to start PowerShell
  execFile(file, args, { windowsHide: true, timeout: 40000 }, (error, out, errors) => error ? fail(Object.assign(error, { errors })) : done(out)))

/** The real reason something failed, in words worth showing. */
function reason (error) {
  if (error.killed) return 'Your laptop was too busy to do that in time. Close something heavy and try again.'
  const first = String(error.errors || '').split('\n').map(l => l.trim()).find(Boolean)
  return `Windows didn't let me do that${first ? ': ' + first.slice(0, 160) : ` (${error.code ?? 'no reason given'}).`}`
}
const powershell = script => run('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command', script])

// Windows' own media keys
const keys = { louder: [175, 5], quieter: [174, 5], mute: [173, 1], pause: [179, 1], next: [176, 1], previous: [177, 1] }
const mediaKey = ([code, times]) => powershell(`$w = New-Object -ComObject WScript.Shell; 1..${times} | ForEach-Object { $w.SendKeys([string][char]${code}) }`)

const brightness = level => powershell('(Get-WmiObject -Namespace root/wmi -Class WmiMonitorBrightnessMethods).WmiSetBrightness(1,' + Math.min(100, Math.max(10, Math.round(level) || 50)) + ')')

/** Program names from Windows' task list that match what was asked. System programs never match. */
const system = /^(system|idle|registry|smss|csrss|wininit|winlogon|services|lsass|svchost|dwm|explorer|fontdrvhost|conhost|sihost|taskhostw|breezy assistant|electron)$/i
function programs (tasklist, asked) {
  const wanted = asked.toLowerCase().replace(/[^a-z0-9]/g, '')
  const names = [...tasklist.matchAll(/^"([^"]+)\.exe"/gmi)].map(m => m[1])
  return [...new Set(names)].filter(n => !system.test(n) && wanted.length > 2 && n.toLowerCase().replace(/[^a-z0-9]/g, '').includes(wanted))
}

module.exports = {
  programs,
  reason,
  media: action => mediaKey(keys[action]),
  brightness,
  lock: () => run('rundll32.exe', ['user32.dll,LockWorkStation']),
  running: () => run('tasklist.exe', ['/fo', 'csv', '/nh']),
  // No /F: the program is asked to close, so it can still offer to save your work
  close: name => run('taskkill.exe', ['/im', name + '.exe']),
  shutdown: restart => run('shutdown.exe', [restart ? '/r' : '/s', '/t', '60']),
  cancelShutdown: () => run('shutdown.exe', ['/a'])
}
