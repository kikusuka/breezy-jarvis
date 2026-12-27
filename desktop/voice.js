// Speaking, shared by the main window and the pop-up.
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
async function talk (text, voice, rate) {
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

