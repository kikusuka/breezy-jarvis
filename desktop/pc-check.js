// Run by the build: the harmless controls must work on real Windows.
const pc = require('./pc')
async function check () {
  await pc.media('quieter')
  const list = await pc.running()
  if (!pc.programs(list, 'node').length) throw new Error('Could not read the running programs')
  console.log('controls ok')
}
check().catch(e => { console.error(e); process.exit(1) })
