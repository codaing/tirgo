import { Select } from '@base-ui/react/select'
import { AnimatePresence, motion } from 'motion/react'
import { type KeyboardEvent, useContext, useEffect, useRef, useState } from 'react'
import { play } from '../audio'
import { SiteLanguage, useCopy } from '../copy'
import { codes, type Lang, languages } from '../languages'
import { Mic } from './icons'
import { Orb } from './Orb'
import { Words } from './Words'

type Step = 'listen' | 'hearing' | 'translating' | 'answer' | 'release' | 'replying'
type Line = { by: 'they' | 'you'; source: string; from: Lang; seconds: number; target?: string; to: Lang }

/** The app's conversation, with its real voices: hear them, then hold the orb to answer. */
export function Demo() {
  const t = useCopy()
  const site = useContext(SiteLanguage)
  const [mine, setMine] = useState<Lang>(site)
  const [theirs, setTheirs] = useState<Lang>(site === 'he' ? 'en' : 'es')
  const [step, setStep] = useState<Step>('listen')
  const [lines, setLines] = useState<Line[]>([])
  const level = useRef(0)
  const running = useRef<AbortController>(undefined)
  const setLevel = (v: number) => { level.current = v }

  const begin = () => {
    running.current?.abort()
    return (running.current = new AbortController()).signal
  }
  const reset = () => { begin(); setLevel(0); setLines([]); setStep('listen') }
  useEffect(() => () => running.current?.abort(), [])

  /** A stopped run ends quietly; without sound the text still tells the story. */
  const say = async (clip: string, signal: AbortSignal, started: (seconds: number) => void) => {
    try { await play(clip, signal, setLevel, started) } catch (e) {
      if (signal.aborted) throw e
      started(2)
      await new Promise((r) => setTimeout(r, 2500))
      signal.throwIfAborted()
    }
  }

  const listen = async () => {
    const signal = begin()
    try {
      setStep('hearing')
      await say(`they-${theirs}`, signal, (seconds) =>
        setLines([{ by: 'they', source: languages[theirs].they, from: theirs, seconds: seconds * 0.85, to: mine }]))
      setStep('translating')
      await say(`hear-${mine}`, signal, () => setLines((l) => l.map((x) => ({ ...x, target: languages[mine].they }))))
      setStep('answer')
    } catch { /* stopped */ }
  }

  const hold = () => {
    const signal = begin()
    setStep('release')
    setLines((l) => [...l.filter((x) => x.by === 'they'), { by: 'you', source: languages[mine].reply, from: mine, seconds: 1, to: theirs }])
    const from = performance.now()
    const speak = () => { // the visitor's own voice is only imagined here: no microphone
      if (signal.aborted) return
      const at = (performance.now() - from) / 1000
      setLevel(0.35 + 0.3 * Math.sin(at * 9) * Math.sin(at * 3.7))
      requestAnimationFrame(speak)
    }
    speak()
  }

  const release = async () => {
    if (step !== 'release') return
    const signal = begin()
    try {
      setLevel(0)
      setStep('replying')
      await say(`reply-${theirs}`, signal, () =>
        setLines((l) => l.map((x) => (x.by === 'you' ? { ...x, target: languages[theirs].reply } : x))))
      setStep('answer')
    } catch { /* stopped */ }
  }

  const choose = (who: 'mine' | 'theirs', l: Lang) => { // the other side's language swaps the two
    if (who === 'mine') { if (l === theirs) setTheirs(mine); setMine(l) } else { if (l === mine) setMine(theirs); setTheirs(l) }
    reset()
  }

  const canHold = step === 'answer' || step === 'release'
  const isKey = (e: KeyboardEvent) => e.key === ' ' || e.key === 'Enter'
  return (
    <div className="demo">
      <div className="transcript" aria-live="polite">
        <AnimatePresence initial={false}>
          {lines.map((line, i) => (
            <motion.div key={line.by + line.from} layout="position" className={`line ${line.by}`}
              initial={{ opacity: 0 }} animate={{ opacity: i === lines.length - 1 ? 1 : 0.4 }} exit={{ opacity: 0 }}>
              {line.target && <Words className="target" text={line.target} lang={line.to} />}
              <Words className="source" text={line.source} lang={line.from} seconds={line.seconds} />
            </motion.div>
          ))}
        </AnimatePresence>
      </div>
      <button type="button" className="orb" aria-label={t[step]}
        onClick={() => { if (step === 'listen') listen() }}
        onPointerDown={(e) => { if (step === 'answer') { e.currentTarget.setPointerCapture(e.pointerId); hold() } }}
        onPointerUp={release} onPointerCancel={release} onContextMenu={(e) => e.preventDefault()}
        onKeyDown={(e) => { if (canHold && isKey(e)) { e.preventDefault(); if (!e.repeat && step === 'answer') hold() } }}
        onKeyUp={(e) => { if (canHold && isKey(e)) { e.preventDefault(); release() } }}
        onBlur={release}>
        <Orb mood={step === 'release' || step === 'replying' ? 'you' : 'they'} level={level} />
        <Mic />
      </button>
      <div className="status">
        <AnimatePresence mode="wait" initial={false}>
          <motion.span key={step} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -6 }} transition={{ duration: 0.16 }}>
            {t[step]}
          </motion.span>
        </AnimatePresence>
        <button type="button" className="again" onClick={reset} style={{ visibility: step === 'listen' ? 'hidden' : 'visible' }}>{t.again}</button>
      </div>
      <div className="pair">
        <Language label={t.they} value={theirs} choose={(l) => choose('theirs', l)} />
        <Language label={t.you} value={mine} choose={(l) => choose('mine', l)} />
      </div>
    </div>
  )
}

function Language({ label, value, choose }: { label: string; value: Lang; choose: (l: Lang) => void }) {
  const site = useContext(SiteLanguage)
  return (
    <Select.Root value={value} onValueChange={(l) => l && choose(l)} items={codes.map((c) => ({ value: c, label: languages[c][site] }))}>
      <Select.Trigger className="language" aria-label={label}>
        <span className="soft">{label}</span>
        <Select.Value />
      </Select.Trigger>
      <Select.Portal>
        <Select.Positioner sideOffset={8} alignItemWithTrigger={false} className="above">
          <Select.Popup className="popup" dir={site === 'he' ? 'rtl' : 'ltr'}>
            {codes.map((c) => (
              <Select.Item key={c} value={c} className="option"><Select.ItemText>{languages[c][site]}</Select.ItemText></Select.Item>
            ))}
          </Select.Popup>
        </Select.Positioner>
      </Select.Portal>
    </Select.Root>
  )
}
