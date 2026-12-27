const $ = id => document.getElementById(id)
let speaking = false

let prefs = { sky: 'auto', rate: 1, voice: '', name: '' }

function look () {
  const hour = new Date().getHours()
  document.documentElement.dataset.sky = prefs.sky !== 'auto' ? prefs.sky : hour >= 6 && hour < 17 ? 'day' : hour >= 17 && hour < 20 ? 'evening' : 'night'
  $('hi').textContent = prefs.name ? 'HI ' + prefs.name.toUpperCase() : 'HI THERE'
}

const audio = new AudioContext()
let playing = null
let turn = 0

function hush () {
  turn++
  speechSynthesis.cancel()
  playing?.stop()
  playing = null
}

// Breezy's own voice, one sentence at a time so it starts sooner. A Windows voice is the fallback.
async function talk (text, voice = prefs.voice, rate = prefs.rate) {
  hush()
  const mine = turn
  if (!voice) {
    const parts = text.match(/[^.!?\n]+[.!?]*/g) || []
    for (const [i, part] of parts.entries()) {
      const made = await window.breezy.speak(part, rate)
      if (mine !== turn) return
      if (!made) break
      const buffer = audio.createBuffer(1, made.samples.length, made.rate)
      buffer.copyToChannel(made.samples, 0)
      playing = audio.createBufferSource()
      playing.buffer = buffer
      playing.connect(audio.destination)
      await new Promise(done => { playing.onended = done; playing.start() })
      if (mine !== turn) return
      if (i === parts.length - 1) return
    }
  }
  const u = new SpeechSynthesisUtterance(text)
  u.voice = speechSynthesis.getVoices().find(v => v.name === voice) || null
  u.rate = rate
  speechSynthesis.speak(u)
}

function listVoices () {
  const chosen = $('voicePick').value || prefs.voice
  $('voicePick').replaceChildren(new Option('Breezy (Jenny)', ''), ...speechSynthesis.getVoices().map(v => new Option(v.name, v.name)))
  $('voicePick').value = chosen
}
speechSynthesis.addEventListener('voiceschanged', listVoices)
window.breezy.prefs().then(p => { prefs = p; speaking = p.speaking; showVoice(); look(); listVoices() })
look()

function showVoice () {
  $('voice').textContent = speaking ? 'voice on' : 'voice off'
  $('voice').setAttribute('aria-pressed', speaking)
}

function bubble (text, mine) {
  const b = document.createElement('div')
  b.className = mine ? 'bubble mine' : 'bubble'
  b.textContent = text // never as HTML: replies come from outside
  $('chat').append(b)
  b.scrollIntoView()
  return b
}

function preview ({ list, confirm }) {
  const box = document.createElement('div')
  box.className = 'preview'
  const lines = document.createElement('pre')
  lines.textContent = list.join('\n')
  box.append(lines)
  for (const [label, yes] of [['yes, do it', true], ['no', false]]) {
    const button = document.createElement('button')
    button.type = 'button'
    button.className = yes ? 'send' : 'pill'
    button.textContent = label
    button.addEventListener('click', async () => {
      box.querySelectorAll('button').forEach(b => { b.disabled = true })
      bubble((await window.breezy.confirm(confirm, yes)).text, false)
    })
    box.append(button)
  }
  $('chat').append(box)
}

async function send (text) {
  if (!text.trim()) return
  document.body.classList.add('chatting', 'thinking')
  bubble(text, true)
  const answer = bubble('…', false)
  const reply = await window.breezy.say(text)
  answer.textContent = reply.text
  ;(reply.files || []).forEach((name, i) => {
    const file = document.createElement('button')
    file.className = 'pill file'
    file.textContent = name
    file.addEventListener('click', () => window.breezy.openResult(i, name))
    $('chat').append(file)
  })
  if (reply.confirm) preview(reply)
  answer.scrollIntoView()
  document.body.classList.remove('thinking')
  if (speaking) talk(answer.textContent)
}

$('ask').addEventListener('submit', e => { e.preventDefault(); send($('box').value); $('box').value = '' })
document.querySelectorAll('[data-say]').forEach(b => b.addEventListener('click', () => send(b.dataset.say)))
$('voice').addEventListener('click', () => {
  speaking = !speaking
  if (!speaking) hush()
  showVoice()
  window.breezy.setSpeaking(speaking)
})
document.querySelectorAll('[data-fill]').forEach(b => b.addEventListener('click', () => { $('box').value = b.dataset.fill; $('box').focus() }))
document.querySelectorAll('[role=tab]').forEach(tab => tab.addEventListener('click', () => {
  document.querySelectorAll('[role=tab]').forEach(t => {
    t.setAttribute('aria-selected', t === tab)
    $(t.dataset.tab).hidden = t !== tab
  })
}))
$('gear').addEventListener('click', async () => {
  const s = await window.breezy.settings()
  prefs = await window.breezy.prefs()
  for (const id of ['name', 'sky', 'rate', 'shortcut']) $(id).value = prefs[id]
  $('startup').checked = prefs.startup
  listVoices()
  $('voicePick').value = prefs.voice
  $('url').value = s.url
  $('using').textContent = s.model ? 'Connected: ' + s.model : ''
  $('preset').value = [...$('preset').options].some(o => o.value === s.url) ? s.url : ''
  $('model').value = s.model
  $('key').value = ''
  $('key').placeholder = s.hasKey ? 'saved, leave empty to keep' : ''
  $('problem').textContent = ''
  $('settings').showModal()
})
$('preset').addEventListener('change', () => { if ($('preset').value) $('url').value = $('preset').value })
$('hear').addEventListener('click', () => talk("Hi, I'm Breezy.", $('voicePick').value, Number($('rate').value)))
$('cancel').addEventListener('click', () => $('settings').close())
$('keys').addEventListener('submit', async e => {
  e.preventDefault()
  let problem = await window.breezy.setPrefs({
    name: $('name').value, sky: $('sky').value, voice: $('voicePick').value,
    rate: Number($('rate').value), shortcut: $('shortcut').value, startup: $('startup').checked
  })
  prefs = await window.breezy.prefs()
  look()
  // The AI key part is optional. A newly pasted key with an untouched address is detected again.
  const s = await window.breezy.settings()
  const fresh = !document.querySelector('details').open && $('key').value && $('url').value === s.url
  if (fresh) { $('url').value = ''; $('model').value = '' }
  if ($('url').value || $('model').value !== s.model || $('key').value) {
    problem = await window.breezy.save({ url: $('url').value, model: $('model').value, key: $('key').value }) || problem
  }
  $('problem').textContent = problem
  if (!problem) $('settings').close()
})

window.breezy.onNotice(text => { document.body.classList.add('chatting'); bubble(text, false) })
window.breezy.onSummoned(() => $('box').focus())
