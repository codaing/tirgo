let context: AudioContext | undefined
const clips = new Map<string, Promise<AudioBuffer>>()

const load = (name: string) => {
  let clip = clips.get(name)
  if (!clip) {
    clip = fetch(`${import.meta.env.BASE_URL}voice/${name}.m4a`)
      .then((r) => (r.ok ? r.arrayBuffer() : Promise.reject(new Error(`${name}: ${r.status}`))))
      .then((b) => context!.decodeAudioData(b))
    clip.catch(() => clips.delete(name))
    clips.set(name, clip)
  }
  return clip
}

/** Plays a recording, reporting its loudness (0..1) on every frame. `started` gets its length in seconds. */
export async function play(name: string, signal: AbortSignal, onLevel: (level: number) => void, started?: (seconds: number) => void) {
  context ??= new AudioContext()
  await context.resume()
  const buffer = await load(name)
  signal.throwIfAborted()
  const source = new AudioBufferSourceNode(context, { buffer })
  const analyser = new AnalyserNode(context, { fftSize: 1024 })
  source.connect(analyser).connect(context.destination)
  const wave = new Float32Array(analyser.fftSize)
  let frame = 0
  const measure = () => {
    analyser.getFloatTimeDomainData(wave)
    onLevel(Math.min(1, Math.sqrt(wave.reduce((sum, v) => sum + v * v, 0) / wave.length) * 6))
    frame = requestAnimationFrame(measure)
  }
  try {
    await new Promise<void>((resolve, reject) => {
      signal.addEventListener('abort', () => reject(signal.reason), { once: true })
      source.onended = () => resolve()
      source.start()
      started?.(buffer.duration)
      measure()
    })
  } finally {
    cancelAnimationFrame(frame)
    source.onended = null
    source.stop()
    analyser.disconnect()
    onLevel(0)
  }
}
