const $ = id => document.getElementById(id)
let speaking = false

const hour = new Date().getHours()
document.documentElement.dataset.sky = hour >= 6 && hour < 17 ? 'day' : hour >= 17 && hour < 20 ? 'evening' : 'night'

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
  if (speaking) {
    speechSynthesis.cancel()
    speechSynthesis.speak(new SpeechSynthesisUtterance(answer.textContent))
  }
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
  $('url').value = s.url
  $('model').value = s.model
  $('key').value = ''
  $('key').placeholder = s.hasKey ? 'saved, leave empty to keep' : ''
  $('problem').textContent = ''
  $('settings').showModal()
})
$('cancel').addEventListener('click', () => $('settings').close())
$('keys').addEventListener('submit', async e => {
  e.preventDefault()
  const problem = await window.breezy.save({ url: $('url').value, model: $('model').value, key: $('key').value })
  $('problem').textContent = problem
  if (!problem) $('settings').close()
})

window.breezy.onNotice(text => { document.body.classList.add('chatting'); bubble(text, false) })
window.breezy.onSummoned(() => $('box').focus())
