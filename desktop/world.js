// The paper plane tour: it flies to each headline's place while Breezy tells it.
let tour = 0
const pause = ms => new Promise(done => setTimeout(done, ms))

async function fly (stories, from = 0) {
  const mine = ++tour
  if (!$('world').open) {
    $('dots').replaceChildren()
    $('world').showModal()
  }
  for (let i = from; i < stories.length; i++) {
    const s = stories[i]
    $('headline').textContent = s.text // never as HTML: it comes from outside
    $('count').textContent = `${i + 1} of ${stories.length}`
    $('next').onclick = () => { hush(); i + 1 < stories.length ? fly(stories, i + 1) : $('world').close() }
    if ('lat' in s) {
      const x = s.lon + 180
      const y = 90 - s.lat
      $('plane').style.transform = `translate(${x}px, ${y}px)`
      await pause(1600)
      if (mine !== tour) return
      const dot = document.createElementNS('http://www.w3.org/2000/svg', 'circle')
      for (const [k, v] of [['cx', x], ['cy', y], ['r', 3]]) dot.setAttribute(k, v)
      $('dots').append(dot)
    }
    // The reading time also covers voices that don't say when they have finished
    await Promise.all([speaking ? talk(s.text, prefs.voice, prefs.rate) : null, pause(2000 + s.text.length * 55)])
    if (mine !== tour) return
  }
}

$('closeWorld').addEventListener('click', () => $('world').close())
$('world').addEventListener('close', () => { tour++; hush() })
