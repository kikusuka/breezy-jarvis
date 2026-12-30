// Finding and fixing laptop trouble. Looking is free; anything that changes something is asked first.
// Every command is fixed text. Nothing from you or an AI is ever placed inside one.
const fs = require('fs')
const os = require('os')
const path = require('path')
const dns = require('dns').promises
const { execFile } = require('child_process')

const powershell = script => new Promise((done, fail) => execFile('powershell.exe',
  ['-NoProfile', '-NonInteractive', '-EncodedCommand', Buffer.from("$ProgressPreference='SilentlyContinue'\n" + script, 'utf16le').toString('base64')],
  { windowsHide: true, timeout: 60000 }, (error, out) => error ? fail(error) : done(out)))

const gb = n => (n / 1024 ** 3).toFixed(1)
const list = text => [].concat(JSON.parse(text || '[]'))

/** The programs using the most memory, all their windows added together. */
const hogs = async () => list(await powershell(
  'Get-Process | Group-Object ProcessName | ForEach-Object { [pscustomobject]@{ name = $_.Name; mb = [int](($_.Group | Measure-Object WorkingSet64 -Sum).Sum / 1MB) } } | Sort-Object mb -Descending | Select-Object -First 5 | ConvertTo-Json -Compress'))

const startups = async () => list(await powershell(
  '@(Get-CimInstance Win32_StartupCommand | Select-Object -ExpandProperty Name) | ConvertTo-Json -Compress'))

/** The programs keeping the processor busy, measured over two seconds. */
const busy = async () => list(await powershell(
  `$a = @{}; $watch = [Diagnostics.Stopwatch]::StartNew(); Get-Process | ForEach-Object { $a[$_.Id] = $_.CPU }; Start-Sleep -Seconds 3
$cores = [Environment]::ProcessorCount
$now = Get-Process; $seconds = $watch.Elapsed.TotalSeconds
@($now | Where-Object { $a.ContainsKey($_.Id) -and $_.CPU } | ForEach-Object { [pscustomobject]@{ n = $_.ProcessName; s = $_.CPU - $a[$_.Id] } } | Group-Object n | ForEach-Object { [pscustomobject]@{ name = $_.Name; percent = [int](($_.Group | Measure-Object s -Sum).Sum / $seconds / $cores * 100) } } | Sort-Object percent -Descending | Select-Object -First 3) | ConvertTo-Json -Compress`))

// Parts of Windows, and Breezy itself: never offered for closing
const keep = /^(system|idle|registry|memory compression|explorer|svchost|dwm|msmpeng|csrss|wininit|winlogon|services|lsass|audiodg|powershell|breezy assistant|electron)$/i

/** Temporary files older than two days. Links are never followed, so nothing outside the folder is touched.
 *  It waits on the disk between files, so the window keeps moving while there are thousands. */
async function oldTemp (folder = os.tmpdir(), now = Date.now()) {
  const found = []
  const walk = async (dir, depth) => {
    let entries = []
    try { entries = await fs.promises.readdir(dir, { withFileTypes: true }) } catch { return }
    for (const e of entries) {
      const full = path.join(dir, e.name)
      if (e.isSymbolicLink() || found.length >= 20000) continue
      if (e.isDirectory()) { if (depth < 6) await walk(full, depth + 1); continue }
      try {
        const s = await fs.promises.stat(full)
        if (e.isFile() && now - Math.max(s.mtimeMs, s.birthtimeMs) > 2 * 86400000) found.push({ path: full, size: s.size })
      } catch {}
    }
  }
  await walk(folder, 0)
  return found
}

async function remove (files) {
  let count = 0
  let bytes = 0
  for (const f of files) {
    try { await fs.promises.unlink(f.path); count++; bytes += f.size } catch {} // in use, so it stays
  }
  return { count, bytes }
}

const online = () => Promise.race([
  dns.lookup('www.microsoft.com').then(() => true, () => false),
  new Promise(done => setTimeout(done, 5000, false))
])

async function diagnose () {
  const problems = []
  const suggest = []
  const free = os.freemem()
  const total = os.totalmem()
  let working = []
  try { working = (await busy()).filter(b => b.percent >= 25 && !/^powershell$/i.test(b.name)) } catch {}
  let top = []
  try { top = await hogs() } catch {}
  if (free / total < 0.2) {
    problems.push(`Memory is nearly full: ${gb(free)} of ${gb(total)} GB free. Biggest: ${top.slice(0, 3).map(h => `${h.name} ${gb(h.mb * 1024 ** 2)} GB`).join(', ')}.`)
    const closable = top.find(h => !keep.test(h.name))
    if (closable) suggest.push('close ' + closable.name)
  }
  if (working.length) {
    problems.push(`The processor is busy: ${working.map(b => `${b.name} ${b.percent}%`).join(', ')}.`)
    const closable = working.find(b => !keep.test(b.name))
    if (closable && !suggest.includes('close ' + closable.name)) suggest.push('close ' + closable.name)
  }
  try {
    const disk = await fs.promises.statfs(os.homedir())
    if (disk.bavail / disk.blocks < 0.1) {
      problems.push(`Storage is nearly full: ${gb(disk.bavail * disk.bsize)} GB free.`)
      suggest.push('empty recycle bin', 'open storage settings')
    }
  } catch {}
  const junk = (await oldTemp()).reduce((n, f) => n + f.size, 0)
  if (junk > 200 * 1024 ** 2) { problems.push(`${gb(junk)} GB of old temporary files can go.`); suggest.push('clean temp files') }
  try {
    const starting = await startups()
    if (starting.length > 6) { problems.push(`${starting.length} programs start with Windows, which slows startup.`); suggest.push('startup apps') }
  } catch {}
  if (os.uptime() > 3 * 86400) { problems.push(`It hasn't restarted in ${Math.round(os.uptime() / 86400)} days.`); suggest.push('restart') }
  if (!await online()) { problems.push("It can't reach the internet."); suggest.push('fix my internet') }
  const text = problems.length
    ? 'Here is what I found:\n• ' + problems.join('\n• ')
    : `Nothing obvious is wrong: ${gb(free)} of ${gb(total)} GB memory is free and you're online.`
  return { text, suggest }
}

async function fixInternet () {
  try { await powershell('Clear-DnsClientCache') } catch {}
  return await online()
    ? { text: "You're online. I cleared the saved web addresses, so try the page again." }
    : { text: "Still no internet. Turn Wi-Fi off and on, then restart your router. I've put the network page below.", suggest: ['open network settings'] }
}

const pages = { startup: 'ms-settings:startupapps', storage: 'ms-settings:storagesense', network: 'ms-settings:network-status', sound: 'ms-settings:sound', update: 'ms-settings:windowsupdate', bluetooth: 'ms-settings:bluetooth' }

const emptyBin = () => powershell('Clear-RecycleBin -Force -ErrorAction Stop')

/** Lets the paired phone reach Breezy, from this network only. Replaces any "block" answer given earlier. */
function firewallScript (program, port) {
  const p = "'" + program.replace(/['\u2018\u2019]/g, "$&$&") + "'"
  return `$ErrorActionPreference = 'Stop'
Get-NetFirewallApplicationFilter -Program ${p} -ErrorAction SilentlyContinue | Get-NetFirewallRule | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName 'Breezy Assistant phone link' -Direction Inbound -Action Allow -Program ${p} -Protocol TCP -LocalPort ${Number(port)} -RemoteAddress LocalSubnet -Profile Any | Out-Null`
}

// Windows shows its own "allow changes?" box. Saying no changes nothing.
const asAdmin = script => {
  const inner = Buffer.from(script, 'utf16le').toString('base64')
  return powershell(`$ErrorActionPreference = 'Stop'
$p = Start-Process powershell.exe -Verb RunAs -WindowStyle Hidden -Wait -PassThru -ArgumentList '-NoProfile','-EncodedCommand','${inner}'
if ($p.ExitCode -ne 0) { exit 1 }`)
}
const openFirewall = (program, port) => asAdmin(firewallScript(program, port))

const services = { sound: 'Audiosrv', bluetooth: 'bthserv' }
const restartScript = what => `$ErrorActionPreference = 'Stop'\nRestart-Service -Name ${services[what]} -Force`
const restartService = what => asAdmin(restartScript(what))

module.exports = { busy, restartScript, restartService, diagnose, hogs, startups, oldTemp, remove, fixInternet, pages, emptyBin, firewallScript, openFirewall, powershell }
