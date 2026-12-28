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
const command = tts.generate({ text: 'Open my downloads folder.', sid: 0, speed: 1 })
const stream = ears.createStream()
stream.acceptWaveform({ sampleRate: command.sampleRate, samples: command.samples })
ears.decode(stream)
const heard = ears.getResult(stream).text
console.log('heard:', heard)
if (!/download/i.test(heard)) throw new Error('The ears did not understand')
