const $ = id => document.getElementById(id)
let speaking = false

let prefs = { sky: 'auto', rate: 1, voice: '', name: '' }

function look () {
  const hour = new Date().getHours()
  document.documentElement.dataset.sky = prefs.sky !== 'auto' ? prefs.sky : hour >= 6 && hour < 17 ? 'day' : hour >= 17 && hour < 20 ? 'evening' : 'night'
  $('hi').textContent = prefs.name ? 'HI ' + prefs.name.toUpperCase() : 'HI THERE'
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

// No chat log: one answer at a time in Breezy's cloud. Earlier ones become stars.
function element (tag, text, className = '') {
  const e = document.createElement(tag)
  e.textContent = text // never as HTML: replies come from outside
  e.className = className
  return e
}

function cloud (said, ...content) {
  document.body.classList.remove('home')
  $('said').textContent = said ? '“' + said + '”' : ''
  $('chat').hidden = false
  $('chat').replaceChildren(...content)
  $('chat').style.animation = 'none'
  $('chat').offsetWidth // restarts the animation
  $('chat').style.animation = ''
  $('chat').scrollTop = 0
}

function goHome () {
  hush()
  document.body.classList.add('home')
  $('chat').hidden = true
  $('said').textContent = "what's on your mind?"
}

function star (said, text) {
  const s = element('button', '✦', 'star')
  s.title = said || text.slice(0, 60)
  s.setAttribute('aria-label', 'earlier answer: ' + s.title)
  s.addEventListener('click', () => cloud(said, element('p', text)))
  $('stars').append(s)
  while ($('stars').children.length > 12) $('stars').firstChild.remove()
}

function preview ({ list, confirm }) {
  const tags = element('div', '', 'tags')
  list.forEach((line, i) => {
    const tag = element('span', line, 'tag')
    tag.style.animationDelay = Math.min(i, 20) * 40 + 'ms'
    tags.append(tag)
  })
  const buttons = [['yes, do it', true], ['no', false]].map(([label, yes]) => {
    const button = element('button', label, yes ? 'send' : 'puff')
    button.type = 'button'
    button.addEventListener('click', async () => {
      buttons.forEach(b => { b.disabled = true })
      if (yes) tags.classList.add('away')
      const done = await window.breezy.confirm(confirm, yes)
      cloud('', element('p', done.text))
      star('', done.text)
    })
    return button
  })
  return [tags, ...buttons]
}

let latest = 0

async function send (text) {
  if (!text.trim()) return
  const mine = ++latest
  document.body.classList.add('thinking')
  const slow = /fix|wrong|diagnose/i.test(text) ? 'Checking your laptop, about ten seconds…' : /files|news|happening/i.test(text) ? 'Looking…' : '. . .'
  cloud(text, element('p', slow))
  const reply = await window.breezy.say(text)
  star(text, reply.text)
  if (mine !== latest) return
  const files = (reply.files || []).map((name, i) => {
    const file = element('button', name, 'tag file')
    file.addEventListener('click', () => window.breezy.openResult(i, name))
    return file
  })
  // Suggested next steps: one tap says the words for you, and risky ones still ask
  const next = (reply.suggest || []).map(words => {
    const button = element('button', words, 'tag file')
    button.addEventListener('click', () => send(words))
    return button
  })
  cloud(text, element('p', reply.text), ...files, ...next, ...(reply.confirm ? preview(reply) : []))
  document.body.classList.remove('thinking')
  if (reply.news) fly(reply.news)
  else if (speaking) talk(reply.text, prefs.voice, prefs.rate)
}

$('mic').addEventListener('click', () => listen($('mic'), (words, problem) => words ? send(words) : cloud('', element('p', problem))))
$('wisp').addEventListener('click', goHome)
addEventListener('keydown', e => { if (e.key === 'Escape' && !$('settings').open) goHome() })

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
  for (const id of ['name', 'sky', 'rate', 'shortcut', 'popAt']) $(id).value = prefs[id]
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
    rate: Number($('rate').value), shortcut: $('shortcut').value, popAt: $('popAt').value, startup: $('startup').checked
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

window.breezy.onWeather(why => {
  document.body.classList.toggle('stormy', why.length > 0)
  $('storm').hidden = !why.length
  $('storm').textContent = why.length ? `🌧 It's stormy: ${why.join(', ')}. Tap to check.` : ''
})

window.breezy.onNotice(text => { cloud('', element('p', text)); star('', text) })
window.breezy.onSummoned(() => $('box').focus())

async function showPhone () {
  const phone = await window.breezy.phone()
  $('phoneState').textContent = phone.name ? 'Paired with ' + phone.name + '.' : 'No phone paired.'
  $('risk').checked = phone.mayRisk
  $('risk').disabled = !phone.name
  $('forget').hidden = !phone.name
  // Only show choices that mean something right now
  $('risk').parentElement.hidden = !phone.name
  $('badge').hidden = !phone.name
  $('badge').textContent = '✓ ' + phone.name
}
let countdown = 0
const pairStatus = text => { $('pairStatus').textContent = text }
function hideQr () {
  clearInterval(countdown)
  $('qr').hidden = $('qrHelp').hidden = true
  $('qr').removeAttribute('src')
}
$('gear').addEventListener('click', showPhone)
$('pair').addEventListener('click', async () => {
  hideQr()
  const result = await window.breezy.phonePair()
  $('problem').textContent = result.problem || ''
  if (result.problem) return
  $('qr').src = result.image
  $('qr').hidden = $('qrHelp').hidden = false
  const until = Date.now() + 120000
  const tick = () => {
    const left = Math.round((until - Date.now()) / 1000)
    if (left <= 0) { hideQr(); return pairStatus('That code expired. Press pair a phone for a new one.') }
    pairStatus(`Step 1: scan this on your phone. Waiting… ${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}`)
  }
  tick()
  countdown = setInterval(tick, 1000)
})
$('risk').addEventListener('change', () => window.breezy.phoneRisk($('risk').checked))
$('forget').addEventListener('click', async () => { await window.breezy.phoneForget(); hideQr(); pairStatus(''); showPhone() })
window.breezy.onPairStatus(text => { hideQr(); pairStatus(text) })
window.breezy.onPaired(showPhone)
showPhone()
$('settings').addEventListener('close', () => { hideQr(); pairStatus(''); window.breezy.phoneStop() })
window.breezy.onPairDone(() => { if ($('settings').open) $('settings').close() })
$('made').addEventListener('click', () => window.breezy.site())
$('firewall').addEventListener('click', async () => {
  pairStatus('Windows will ask to allow a change. Press Yes.')
  const problem = await window.breezy.phoneFirewall()
  pairStatus(problem || '✓ Connection allowed, from your own network only. Now press pair a phone.')
})

$('logOpen').addEventListener('click', () => window.breezy.logOpen())
$('logDelete').addEventListener('click', () => window.breezy.logDelete())
