const $ = id => document.getElementById(id)
let prefs = { sky: 'auto', rate: 1, voice: '', speaking: true }

function element (tag, text, className = '') {
  const e = document.createElement(tag)
  e.textContent = text // never as HTML: replies come from outside
  e.className = className
  return e
}

async function summoned () {
  // Start clean each time, so an old yes button is never left lying around
  $('out').replaceChildren()
  $('out').hidden = true
  $('box').value = ''
  $('card').style.animation = 'none'
  $('card').offsetWidth // restarts the animation
  $('card').style.animation = ''
  prefs = await window.breezy.prefs()
  const hour = new Date().getHours()
  document.documentElement.dataset.sky = prefs.sky !== 'auto' ? prefs.sky : hour >= 6 && hour < 17 ? 'day' : hour >= 17 && hour < 20 ? 'evening' : 'night'
  document.documentElement.dataset.place = prefs.popAt
  $('box').focus()
}

function show (reply) {
  const answer = element('p', reply.text)
  $('out').replaceChildren(answer)
  ;(reply.files || []).forEach((name, i) => {
    const file = element('button', name, 'chip file')
    file.addEventListener('click', () => window.breezy.openResult(i, name))
    $('out').append(file)
  })
  if (reply.confirm) {
    $('out').append(element('p', reply.list.join('\n')))
    for (const [label, yes] of [['yes, do it', true], ['no', false]]) {
      const button = element('button', label, yes ? 'send' : 'chip')
      button.type = 'button'
      button.addEventListener('click', async () => show(await window.breezy.confirm(reply.confirm, yes)))
      $('out').append(button)
    }
  }
  if (prefs.speaking) talk(reply.text, prefs.voice, prefs.rate)
}

const startListening = () => listen($('mic'), (words, problem) => {
  if (words) return ask(words)
  $('out').hidden = false
  $('out').replaceChildren(element('p', problem))
})

async function ask (text) {
  $('box').value = ''
  $('out').hidden = false
  const waiting = element('p', '…')
  $('out').replaceChildren(element('p', '“' + text + '”'), waiting)
  document.body.classList.add('thinking')
  show(await window.breezy.say(text))
  document.body.classList.remove('thinking')
}
$('ask').addEventListener('submit', e => {
  e.preventDefault()
  const text = $('box').value.trim()
  listen.cancel()
  if (text) ask(text)
})
$('mic').addEventListener('click', startListening)
// Typing means you'd rather type
$('box').addEventListener('input', () => listen.cancel())
$('full').addEventListener('click', () => window.breezy.openFull())
addEventListener('keydown', e => { if (e.key === 'Escape') { hush(); window.breezy.hidePop() } })
window.breezy.onSummoned(async () => { await summoned(); startListening() })
window.breezy.onHidden(() => listen.cancel())
summoned()
