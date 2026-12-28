// Used by the phone app's tests: a laptop that allows the pairing and echoes what it is told.
const { createLink } = require('../link')
let key = null
const link = createLink({ saved: () => key, approve: async () => true, keep: k => { key = k }, handle: async r => ({ text: 'laptop heard ' + r.text }) })
link.server.listen(0, '127.0.0.1', () => console.log(link.server.address().port + ' ' + link.startPairing()))
process.stdin.on('end', () => process.exit(0)).resume()
