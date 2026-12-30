import { AnimatePresence, motion, useReducedMotion } from 'motion/react'
import { useContext, useEffect, useRef, useState } from 'react'
import { play } from '../audio'
import { SiteLanguage, useCopy } from '../copy'
import { direction, type Lang, languages } from '../languages'
import { Hint } from './Hint'
import { Horizon } from './Horizon'
import { Sound } from './icons'

type Beat = { text: string; lang: Lang; clip: string; label: 'they' | 'hear' | 'you' | 'speaker' }

const beats = (theirs: Lang, mine: Lang): Beat[] => [
  { text: languages[theirs].they, lang: theirs, clip: `they-${theirs}`, label: 'they' },
  { text: languages[mine].they, lang: mine, clip: `hear-${mine}`, label: 'hear' },
  { text: languages[mine].reply, lang: mine, clip: '', label: 'you' },
  { text: languages[theirs].reply, lang: theirs, clip: `reply-${theirs}`, label: 'speaker' },
]

/** Conversations translate themselves inside the orb. Silent until asked; then with the app's own voices. */
export function Conversation() {
  const t = useCopy()
  const mine = useContext(SiteLanguage)
  const still = useReducedMotion()
  const others: Lang[] = mine === 'he' ? ['en', 'es', 'ru', 'it', 'de'] : ['es', 'de', 'it', 'he', 'ru']
  const [at, setAt] = useState({ lang: 0, beat: 0 })
  const [sound, setSound] = useState(false)
  const [heard, setHeard] = useState(false)
  const [spread, setSpread] = useState(1.2)
  const level = useRef(0)
  const theirs = others[at.lang % others.length]
  const beat = beats(theirs, mine)[at.beat]

  useEffect(() => {
    const stop = new AbortController()
    const wait = (ms: number) => new Promise<void>((done, fail) => {
      const timer = setTimeout(done, ms)
      stop.signal.addEventListener('abort', () => { clearTimeout(timer); fail(stop.signal.reason) }, { once: true })
    })
    /** A quiet beat still moves the orb, as a voice would. */
    const murmur = async (ms: number) => {
      const from = performance.now()
      let frame = 0
      const move = () => {
        const s = (performance.now() - from) / 1000
        level.current = Math.max(0, 0.32 + 0.3 * Math.sin(s * 8) * Math.sin(s * 3.1)) * Math.min(1, Math.max(0, (ms / 1000 - s) * 3))
        frame = requestAnimationFrame(move)
      }
      move()
      try { await wait(ms) } finally { cancelAnimationFrame(frame); level.current = 0 }
    }
    const run = async () => {
      const seconds = 0.9 + beat.text.length * 0.018
      if (sound && beat.clip) {
        await play(beat.clip, stop.signal, (l) => { level.current = l }, (s) => setSpread(s * 0.8)).catch(async () => {
          if (!stop.signal.aborted) await murmur(seconds * 1000)
        })
        await wait(350)
      } else {
        setSpread(seconds * 0.7)
        await murmur(seconds * 1000)
        await wait(1100)
      }
      if (still && !sound) return // reduced motion: it only moves on when asked for sound
      setAt((x) => (x.beat < 3 ? { ...x, beat: x.beat + 1 } : { lang: x.lang + 1, beat: 0 }))
    }
    run().catch(() => {})
    return () => stop.abort()
  }, [at, beat.clip, beat.text, sound, still])

  const label = { they: t.theySay(languages[theirs][mine]), hear: t.youHear, you: t.youSay, speaker: t.phoneSays }[beat.label]
  const words = beat.text.split(' ')
  return (
    <div className="stage">
      <Horizon mood={at.beat < 2 ? 'they' : 'you'} level={level} />
      <div className="speech" aria-hidden>
        <AnimatePresence mode="popLayout" initial={false}>
          <motion.div key={`${at.lang}-${at.beat}`} exit={{ opacity: 0, filter: 'blur(14px)', scale: 0.97 }} transition={{ duration: 0.45 }}>
            <motion.span className="label" initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ duration: 0.4 }}>{label}</motion.span>
            <p lang={beat.lang} dir={direction(beat.lang)}>
              {words.map((word, i) => (
                <motion.span key={i} initial={{ opacity: 0, filter: 'blur(10px)', y: 8 }} animate={{ opacity: 1, filter: 'blur(0px)', y: 0 }}
                  transition={{ duration: 0.5, delay: 0.1 + (i / words.length) * spread }}>{word}{' '}</motion.span>
              ))}
            </p>
          </motion.div>
        </AnimatePresence>
      </div>
      <button type="button" className="sound" aria-pressed={sound}
        onClick={() => { setSound(!sound); setHeard(true); setAt((x) => (sound ? x : { ...x, beat: 0 })) }}>
        <Sound on={sound} />{sound ? t.mute : t.unmute}
        <AnimatePresence>{!heard && <Hint key="hint">{t.hint}</Hint>}</AnimatePresence>
      </button>
    </div>
  )
}
