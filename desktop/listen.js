// The mic is on only between a press and the end of your sentence.
let listening = null

async function listen (button, done) {
  if (listening) return listening() // a second press means "that's it"
  hush()
  let stream
  try {
    stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } })
  } catch { return done(null, "I can't use the mic. Allow it in Windows settings under Privacy, Microphone.") }
  const context = new AudioContext({ sampleRate: 16000 })
  const source = context.createMediaStreamSource(stream)
  const tap = context.createScriptProcessor(4096, 1, 1)
  const chunks = []
  let spoke = false
  let quiet = 0
  let total = 0
  const close = () => {
    listening = null
    tap.disconnect()
    stream.getTracks().forEach(t => t.stop())
    context.close()
    button.classList.remove('hearing')
    button.textContent = 'mic'
  }
  const finish = async () => {
    close()
    if (!spoke) return done(null, "I didn't hear anything.")
    const all = new Float32Array(chunks.reduce((n, c) => n + c.length, 0))
    chunks.reduce((at, c) => { all.set(c, at); return at + c.length }, 0)
    button.textContent = 'thinking…'
    const words = await window.breezy.hear(all.subarray(0, 16000 * 15))
    button.textContent = 'mic'
    done(words, words ? '' : "I couldn't make that out.")
  }
  tap.onaudioprocess = e => {
    const chunk = new Float32Array(e.inputBuffer.getChannelData(0))
    chunks.push(chunk)
    total += chunk.length
    const loud = Math.sqrt(chunk.reduce((n, v) => n + v * v, 0) / chunk.length) > 0.015
    spoke = spoke || loud
    quiet = loud ? 0 : quiet + chunk.length
    // stop after a pause, after silence, or at twelve seconds
    if ((spoke && quiet > 16000 * 1.3) || (!spoke && total > 16000 * 5) || total > 16000 * 12) finish()
  }
  source.connect(tap)
  tap.connect(context.destination)
  listening = finish
  listen.cancel = () => { if (listening) close() }
  button.classList.add('hearing')
  button.textContent = 'listening…'
}
listen.cancel = () => {}
