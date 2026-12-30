// Run by the build: the harmless controls must work on real Windows.
const pc = require('./pc')
async function check () {
  await pc.media('quieter')
  const list = await pc.running()
  if (!pc.programs(list, 'node').length) throw new Error('Could not read the running programs')
  const fixer = require('./fixer')
  if (!(await fixer.hogs()).length) throw new Error('Could not see memory use')
  await fixer.startups()
  const busy = await fixer.busy()
  if (!Array.isArray(busy) || !busy.length || !('percent' in busy[0])) throw new Error('Could not measure the processor')
  console.log((await fixer.diagnose()).text)
  // The build machine is an administrator, so the firewall rule can be made and checked for real
  await fixer.powershell(fixer.firewallScript(process.execPath, 47615))
  await fixer.powershell(fixer.firewallScript(process.execPath, 47615))
  const rules = await fixer.powershell("@(Get-NetFirewallRule -DisplayName 'Breezy Assistant phone link').Count")
  if (rules.trim() !== '1') throw new Error('Firewall rule count was ' + rules)
  console.log('controls ok')
}
check().catch(e => { console.error(e); console.log('::error::' + String(e.message).slice(0, 500).replace(/\n/g, ' ')); process.exit(1) })
