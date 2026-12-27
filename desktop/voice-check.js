// Run by the build: fails if the voice can't make sound on this system.
const { OfflineTts } = require('sherpa-onnx-node')
const tts = new OfflineTts({ model: { vits: { model: 'voice/voice.onnx', tokens: 'voice/tokens.txt', dataDir: 'voice/espeak-ng-data' } } })
const audio = tts.generate({ text: "Hi, I'm Breezy.", sid: 0, speed: 1 })
if (!(audio.samples.length > audio.sampleRate / 2)) throw new Error('The voice made no sound')
console.log('voice ok,', (audio.samples.length / audio.sampleRate).toFixed(1), 'seconds')
