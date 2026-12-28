// Makes Breezy's voice on this laptop, in its own process so the window never freezes.
const path = require('path')
let tts = null

let ears = null

function hear (samples, folder) {
  if (!ears) {
    const { OfflineRecognizer } = require('sherpa-onnx-node')
    ears = new OfflineRecognizer({
      featConfig: { sampleRate: 16000, featureDim: 80 },
      modelConfig: {
        whisper: { encoder: path.join(folder, 'ears-encoder.onnx'), decoder: path.join(folder, 'ears-decoder.onnx') },
        tokens: path.join(folder, 'ears-tokens.txt'),
        numThreads: 2
      }
    })
  }
  const stream = ears.createStream()
  stream.acceptWaveform({ sampleRate: 16000, samples })
  ears.decode(stream)
  return ears.getResult(stream).text.trim()
}

process.parentPort.on('message', ({ data: { id, text, speed, folder, samples } }) => {
  try {
    if (samples) return process.parentPort.postMessage({ id, heard: hear(samples, folder) })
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
