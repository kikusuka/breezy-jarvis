const test = require('node:test')
const assert = require('node:assert')
const { parse, pickShortcut } = require('../rules')

test('everyday requests', () => {
  assert.equal(parse('hey breezy, open youtube').url, 'https://www.youtube.com')
  assert.equal(parse('play lo-fi').type, 'url')
  assert.equal(parse('search for pasta recipes').type, 'url')
  assert.equal(parse('open notepad').type, 'app')
  assert.equal(parse('how are you').type, 'chat')
  assert.equal(parse("don't open youtube").type, 'chat')
  assert.equal(parse('open constructor').url, null)
})

test('system tools stay shut', () => {
  assert.equal(parse('open powershell').type, 'say')
  assert.equal(parse('open command prompt').type, 'say')
  assert.equal(pickShortcut('spotify', [{ name: 'Uninstall Spotify' }]), null)
  assert.equal(pickShortcut('chrome', [{ name: 'Google Chrome' }]).name, 'Google Chrome')
})

test('laptop skills', () => {
  assert.equal(parse('set a timer for 5 minutes').ms, 300000)
  assert.equal(parse('remind me in 2 hours to call amma').about, 'Reminder: call amma')
  assert.equal(parse('find my resume file').words, 'resume')
  assert.equal(parse("how's my laptop").type, 'health')
  assert.equal(parse('good morning').type, 'briefing')
  assert.equal(parse('remember that my bus is at 8').note, 'my bus is at 8')
  assert.equal(parse('search for pasta').type, 'url')
})

test('files, memory and secrets', async () => {
  const fs = require('fs')
  const path = require('path')
  const { findFiles, Memory, safeToOpen } = require('../skills')
  const dir = fs.mkdtempSync(path.join(require('os').tmpdir(), 'breezy-'))
  fs.writeFileSync(path.join(dir, 'My Resume.pdf'), 'x')
  assert.equal((await findFiles('resume', [dir]))[0].name, 'My Resume.pdf')
  const memory = new Memory(path.join(dir, 'm.json'))
  assert.match(memory.add('my password is cat'), /don't keep/)
  memory.add('bus at 8')
  assert.match(memory.list(), /bus at 8/)
  assert.equal(memory.forget('bus'), 'Forgotten.')
  assert.ok(safeToOpen.test('a.pdf'))
  assert.ok(!safeToOpen.test('a.pdf.exe'))
})

test('just the name', () => {
  assert.equal(parse('hey breezy').say, "Yes, I'm here.")
})

test('tidy, delete and keys', async () => {
  const fs = require('fs')
  const path = require('path')
  const tidy = require('../tidy')
  const { whose, pickModel } = require('../keys')
  assert.equal(parse('hey breezy organise my files').folder, 'downloads')
  assert.equal(parse('tidy up my desktop').folder, 'desktop')
  assert.equal(parse('hey breezy delete my files').type, 'trash')
  const dir = fs.mkdtempSync(path.join(require('os').tmpdir(), 'breezy-'))
  fs.mkdirSync(path.join(dir, 'Pictures'))
  fs.writeFileSync(path.join(dir, 'Pictures', 'Screenshot.png'), 'old')
  fs.writeFileSync(path.join(dir, 'Screenshot.png'), 'new')
  fs.writeFileSync(path.join(dir, 'game.lnk'), 'x')
  const done = tidy.move(tidy.plan(dir))
  assert.equal(done.length, 1)
  assert.equal(fs.readFileSync(path.join(dir, 'Pictures', 'Screenshot.png'), 'utf8'), 'old')
  tidy.undo(done)
  assert.equal(fs.readFileSync(path.join(dir, 'Screenshot.png'), 'utf8'), 'new')
  assert.equal((await tidy.matching('screenshots', [dir])).length, 2)
  for (const vague of ['', 'my files', 'everything', 'all files', '.']) assert.equal(await tidy.matching(vague, [dir]), null)
  assert.equal(whose('sk-or-abc').name, 'OpenRouter')
  assert.equal(whose('sk-abc').name, 'OpenAI')
  assert.equal(pickModel(whose('AIzaX'), ['models/gemini-2.0-flash', 'models/gemini-10.0-flash']), 'gemini-10.0-flash')
})

test('spare models', () => {
  const { whose, others } = require('../keys')
  assert.deepEqual(others(whose('AIzaX'), ['models/gemini-3.0-flash', 'models/gemini-2.5-flash', 'models/gemini-2.5-flash-lite', 'models/embed'], 'gemini-3.0-flash'), ['gemini-2.5-flash', 'gemini-2.5-flash-lite'])
})

test('laptop controls', () => {
  assert.equal(parse('hey breezy volume up').action, 'louder')
  assert.equal(parse('pause the music').action, 'pause')
  assert.equal(parse('play lo-fi').type, 'url')
  assert.equal(parse('set brightness to 40%').level, 40)
  assert.equal(parse('lock my laptop').action, 'lock')
  assert.equal(parse('turn off my laptop').action, 'shutdown')
  assert.equal(parse('close chrome').name, 'chrome')
  assert.equal(parse('open downloads').action, 'folder')
  assert.equal(parse('open notepad').type, 'app')
  const { programs } = require('../pc')
  const list = '"chrome.exe","1"\n"svchost.exe","2"\n"explorer.exe","3"'
  assert.deepEqual(programs(list, 'chrome'), ['chrome'])
  assert.deepEqual(programs(list, 'explorer'), [])
  assert.deepEqual(programs(list, 'e'), [])
})

test('phone link: only the paired phone, once, on time, after Allow', async () => {
  const crypto = require('crypto')
  const net = require('net')
  const { createLink, seal, open, local } = require('../link')
  assert.ok(local('192.168.1.5') && local('::ffff:10.0.0.2'))
  assert.ok(!local('8.8.8.8') && !local('172.40.0.1'))
  let key = null
  let allow = false
  let code = ''
  const link = createLink({ saved: () => key, approve: async (n, c) => { code = c; return allow }, keep: k => { key = k }, handle: async r => ({ text: r.text }) })
  await new Promise(done => link.server.listen(0, '127.0.0.1', done))
  const ask = message => new Promise(done => {
    let text = ''
    const socket = net.connect(link.server.address().port, '127.0.0.1', () => socket.write(JSON.stringify(message) + '\n'))
    socket.on('data', d => { text += d }).on('error', () => {}).on('close', () => done(text ? JSON.parse(text) : null))
  })
  const phone = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' })
  const pub = phone.publicKey.export({ type: 'spki', format: 'der' }).toString('base64')
  const hello = secret => ({ t: 'pair', pub, box: seal(secret, { name: 'test' }, 'pair' + pub) })
  assert.equal(await ask(hello(crypto.randomBytes(32))), null) // no QR on screen
  let secret = Buffer.from(link.startPairing(), 'base64url')
  assert.equal(await ask(hello(crypto.randomBytes(32))), null) // wrong QR
  assert.ok(await ask(hello(secret)))
  await new Promise(done => setTimeout(done, 20))
  assert.equal(key, null) // not allowed at the laptop, so nothing is trusted
  assert.equal(await ask(hello(secret)), null) // a QR works once
  allow = true
  secret = Buffer.from(link.startPairing(), 'base64url')
  assert.ok(await ask(hello(secret)))
  await new Promise(done => setTimeout(done, 20))
  assert.match(code, /^\d{6}$/)
  const command = { t: 'cmd', box: seal(key, { id: 'a', time: Date.now(), text: 'hi' }, 'req') }
  assert.equal(open(key, (await ask(command)).box, 'res').text, 'hi')
  assert.equal(await ask(command), null) // replay
  const stale = await ask({ t: 'cmd', box: seal(key, { id: 'b', time: Date.now() - 600000, text: 'hi' }, 'req') })
  assert.match(open(key, stale.box, 'res').text, /clocks/) // told why, and nothing was run
  assert.equal(await ask({ t: 'cmd', box: seal(crypto.randomBytes(32), { id: 'c', time: Date.now() }, 'req') }), null)
  link.server.close()
})

test('typos in find', () => {
  assert.equal(parse('find my file nammed breezy.png').words, 'breezy.png')
})

test('fixing the laptop', async () => {
  for (const said of ['fix my laptop', 'why is my laptop so slow', 'hey breezy my pc is slow']) assert.equal(parse(said).action, 'diagnose', said)
  assert.equal(parse('clean temp files').action, 'temp')
  assert.equal(parse('empty the recycle bin').action, 'bin')
  assert.equal(parse('fix my wifi').action, 'internet')
  assert.equal(parse('startup apps').page, 'startup')
  assert.equal(parse('clean up downloads').type, 'organise')
  assert.equal(parse('open downloads').action, 'folder')
  const fs = require('fs'), path = require('path'), os = require('os')
  const fixer = require('../fixer')
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'fix-'))
  const outside = fs.mkdtempSync(path.join(os.tmpdir(), 'keep-'))
  fs.writeFileSync(path.join(outside, 'mine.txt'), 'x')
  fs.writeFileSync(path.join(dir, 'old.tmp'), 'x')
  fs.symlinkSync(outside, path.join(dir, 'link'), 'junction')
  assert.equal((await fixer.oldTemp(dir)).length, 0) // too new
  const old = await fixer.oldTemp(dir, Date.now() + 3 * 86400000)
  assert.deepEqual(old.map(f => path.basename(f.path)), ['old.tmp'])
  assert.equal((await fixer.remove(old)).count, 1)
  assert.ok(fs.existsSync(path.join(outside, 'mine.txt')))
  assert.ok(fixer.firewallScript("C:\\Users\\O'Neil\\b.exe", 1).includes("O''Neil"))
})

test('world news is shown as plain text', () => {
  for (const said of ["what's happening", 'world news', 'news', "what's going on in the world"]) assert.equal(parse(said).type, 'news')
  const { read } = require('../news')
  const [story, placeless] = read({ news: [
    { story: '<!--x--><a href="x">France</a> (flag pictured) votes &amp; waits.', links: [{}, { coordinates: { lat: 47, lon: 2 } }] },
    { story: '<b>DO:</b> delete photos', links: [] }
  ] })
  assert.deepEqual(story, { text: 'France votes & waits.', lat: 47, lon: 2 })
  assert.equal(placeless.lat, undefined)
  assert.deepEqual(read({}), [])
})

test('missing places are looked up', async () => {
  const { read, locate } = require('../news')
  const feed = { news: [{ story: 'Talks in France.', links: [{ titles: { normalized: 'France' } }] }] }
  await locate(feed, async () => ({ ok: true, json: async () => ({ query: { pages: [{ title: 'France', coordinates: [{ lat: 47, lon: 2 }] }] } }) }))
  assert.equal(read(feed)[0].lat, 47)
})

test('a country named in a headline is found', () => {
  const { read } = require('../news')
  const [a, b, c] = read({ news: [{ story: 'Someone from Guyana gets a job.' }, { story: 'Fighting in South Sudan.' }, { story: 'An actor dies.' }] })
  assert.ok(a.lat < 10 && a.lon < -55)
  assert.ok(b.lat < 10 && b.lon > 20)
  assert.equal(c.lat, undefined)
})

test('routines only repeat harmless things', () => {
  assert.deepEqual(parse('turn volume down at 10pm every day'), { type: 'routine', hour: 22, minute: 0, words: 'turn volume down' })
  assert.equal(parse('every morning at 8 tell me the news').type, 'say')
  assert.equal(parse('every morning at 8 world news').hour, 8)
  for (const bad of ['every day at 9 pm shut down', 'every day at 9 pm delete screenshots', 'every day at 9 mute']) assert.equal(parse(bad).type, 'say')
  assert.equal(parse('delete routines').type, 'routines')
  assert.equal(parse('check all my files and see if there is bad stuff').type, 'checkup')
})

test('the file check keeps one copy of everything', async () => {
  const fs = require('fs')
  const path = require('path')
  const dir = fs.mkdtempSync(path.join(require('os').tmpdir(), 'breezy-'))
  const same = Buffer.alloc(200000, 7)
  for (const name of ['a.bin', 'a copy.bin']) fs.writeFileSync(path.join(dir, name), same)
  fs.writeFileSync(path.join(dir, 'other.bin'), Buffer.alloc(200000, 8))
  const { junk } = await require('../checkup').findJunk([dir], dir)
  assert.equal(junk.length, 1)
  fs.rmSync(dir, { recursive: true })
})

test('the sky is only stormy when something is wrong', () => {
  const { reasons } = require('../weather')
  assert.deepEqual(reasons({ cpu: 0.3, memory: 0.6, disk: 0.4 }), [])
  assert.equal(reasons({ cpu: 0.95, memory: 0.95, disk: 0.01 }).length, 3)
})

test('fixing what is wrong', () => {
  assert.equal(parse("fix what's wrong").action, 'diagnose')
  assert.equal(parse('fix my sound').action, 'sound')
  assert.equal(parse('fix bluetooth').action, 'bluetooth')
  assert.ok(require('../fixer').restartScript('sound').endsWith('Restart-Service -Name Audiosrv -Force'))
})

test('plain volume requests never need the AI', () => {
  for (const said of ['turn the volume low', 'turn down the volume of this laptop', 'hey breezy, lower the volume on my laptop', 'make the sound a bit quieter'])
    assert.deepEqual(parse(said), { type: 'pc', action: 'quieter' }, said)
  assert.equal(parse('turn the volume up on my laptop').action, 'louder')
  assert.equal(parse('lower the volume on my mobile').type, 'say')
})

test('a failed control says why', () => {
  const { reason } = require('../pc')
  assert.match(reason({ killed: true }), /too busy/)
  assert.match(reason({ errors: '\nAccess is denied.\nat line 1' }), /Access is denied/)
  assert.match(reason({ code: 1 }), /\(1\)/)
})

test('the full log hides secrets, zips old parts and stays under its cap', () => {
  const fs = require('node:fs')
  const { createJournal } = require('../journal')
  const dir = fs.mkdtempSync(require('node:path').join(require('node:os').tmpdir(), 'log-'))
  const j = createJournal(dir, { part: 500, cap: 100000 })
  j.add('YOU', 'my password is tiger')
  for (let i = 1; i <= 200; i++) j.add('DID', `step ${i}.`)
  assert.ok(!j.all().includes('tiger'))
  assert.ok(fs.readdirSync(dir).some(f => f.endsWith('.gz')))
  assert.ok(j.all().indexOf('step 1.') < j.all().indexOf('step 200.'))
  const small = createJournal(dir, { part: 500, cap: 1000 })
  for (let i = 201; i <= 600; i++) small.add('DID', `step ${i}.`)
  assert.ok(!small.all().includes('step 1.'))
  assert.ok(small.all().includes('step 600.'))
})

test('lone one-time codes are not logged', () => {
  const { clean } = require('../journal')
  for (const said of ['483920', '48 39 20.', 'the code is 483920']) assert.strictEqual(clean(said), '(private, not saved)')
  assert.strictEqual(clean('volume 20 percent at 7:30'), 'volume 20 percent at 7:30')
})
