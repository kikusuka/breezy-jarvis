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
