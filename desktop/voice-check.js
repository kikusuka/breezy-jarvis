// Run by the build: fails if the voice can't make sound on this system.
const { OfflineTts, OfflineRecognizer } = require('sherpa-onnx-node')
const tts = new OfflineTts({ model: { vits: { model: 'voice/voice.onnx', tokens: 'voice/tokens.txt', dataDir: 'voice/espeak-ng-data' } } })
const audio = tts.generate({ text: "Hi, I'm Breezy.", sid: 0, speed: 1 })
if (!(audio.samples.length > audio.sampleRate / 2)) throw new Error('The voice made no sound')
console.log('voice ok,', (audio.samples.length / audio.sampleRate).toFixed(1), 'seconds')

// And the ears: Breezy says a command, then has to understand it
const ears = new OfflineRecognizer({
  featConfig: { sampleRate: 16000, featureDim: 80 },
  modelConfig: { whisper: { encoder: 'voice/ears-encoder.onnx', decoder: 'voice/ears-decoder.onnx' }, tokens: 'voice/ears-tokens.txt' }
})
// The voice varies a little on every run, so the ears get three tries
const tries = []
for (let i = 0; i < 3 && !tries.some(h => /download/i.test(h)); i++) {
  const command = tts.generate({ text: 'Please open the downloads folder on my laptop.', sid: 0, speed: 0.9 })
  const stream = ears.createStream()
  stream.acceptWaveform({ sampleRate: command.sampleRate, samples: command.samples })
  ears.decode(stream)
  tries.push(ears.getResult(stream).text)
}
console.log('::notice::the ears heard: ' + tries.join(' | '))
if (!tries.some(h => /download/i.test(h))) {
  console.log('::error::the ears did not understand: ' + tries.join(' | '))
  process.exit(1)
}
