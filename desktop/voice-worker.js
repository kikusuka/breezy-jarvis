// Makes Breezy's voice on this laptop, in its own process so the window never freezes.
const path = require('path')
let tts = null

process.parentPort.on('message', ({ data: { id, text, speed, folder } }) => {
  try {
    if (!tts) {
      const { OfflineTts } = require('sherpa-onnx-node')
      tts = new OfflineTts({
        model: {
          vits: { model: path.join(folder, 'voice.onnx'), tokens: path.join(folder, 'tokens.txt'), dataDir: path.join(folder, 'espeak-ng-data') },
          numThreads: 2
        },
        maxNumSentences: 1
      })
    }
    const audio = tts.generate({ text, sid: 0, speed, enableExternalBuffer: false })
    process.parentPort.postMessage({ id, samples: audio.samples, rate: audio.sampleRate })
  } catch (e) {
    process.parentPort.postMessage({ id, error: String(e.message || e) })
  }
})
