const $ = id => document.getElementById(id)
let speaking = false

let prefs = { sky: 'auto', rate: 1, voice: '', name: '' }

function look () {
  const hour = new Date().getHours()
  document.documentElement.dataset.sky = prefs.sky !== 'auto' ? prefs.sky : hour >= 6 && hour < 17 ? 'day' : hour >= 17 && hour < 20 ? 'evening' : 'night'
  $('hi').textContent = prefs.name ? 'HI ' + prefs.name.toUpperCase() : 'HI THERE'
}

function talk (text, voice = prefs.voice, rate = prefs.rate) {
  speechSynthesis.cancel()
  const u = new SpeechSynthesisUtterance(text)
  u.voice = speechSynthesis.getVoices().find(v => v.name === voice) || null
  u.rate = rate
  speechSynthesis.speak(u)
}

function listVoices () {
  const chosen = $('voicePick').value || prefs.voice
  $('voicePick').replaceChildren(new Option('Windows default', ''), ...speechSynthesis.getVoices().map(v => new Option(v.name, v.name)))
  $('voicePick').value = chosen
}
speechSynthesis.addEventListener('voiceschanged', listVoices)
window.breezy.prefs().then(p => { prefs = p; look(); listVoices() })
look()

function bubble (text, mine) {
  const b = document.createElement('div')
  b.className = mine ? 'bubble mine' : 'bubble'
  b.textContent = text // never as HTML: replies come from outside
  $('chat').append(b)
  b.scrollIntoView()
  return b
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
  answer.scrollIntoView()
  document.body.classList.remove('thinking')
  if (speaking) talk(answer.textContent)
}

$('ask').addEventListener('submit', e => { e.preventDefault(); send($('box').value); $('box').value = '' })
document.querySelectorAll('[data-say]').forEach(b => b.addEventListener('click', () => send(b.dataset.say)))
$('voice').addEventListener('click', () => {
  speaking = !speaking
  if (!speaking) speechSynthesis.cancel()
  $('voice').textContent = speaking ? 'voice on' : 'voice off'
  $('voice').setAttribute('aria-pressed', speaking)
})
$('gear').addEventListener('click', async () => {
  const s = await window.breezy.settings()
  prefs = await window.breezy.prefs()
  for (const id of ['name', 'sky', 'rate', 'shortcut']) $(id).value = prefs[id]
  $('startup').checked = prefs.startup
  listVoices()
  $('voicePick').value = prefs.voice
  $('url').value = s.url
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
  // The AI key part is optional; only save it if it was touched
  if ($('url').value || $('model').value || $('key').value) {
    problem = await window.breezy.save({ url: $('url').value, model: $('model').value, key: $('key').value }) || problem
  }
  $('problem').textContent = problem
  if (!problem) $('settings').close()
})

window.breezy.onNotice(text => { document.body.classList.add('chatting'); bubble(text, false) })
window.breezy.onSummoned(() => $('box').focus())
