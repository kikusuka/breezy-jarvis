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
