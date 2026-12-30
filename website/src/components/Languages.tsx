import { AnimatePresence, motion } from 'motion/react'
import { useContext, useEffect, useRef, useState } from 'react'
import { play } from '../audio'
import { SiteLanguage, useCopy } from '../copy'
import { codes, type Lang, languages } from '../languages'
import { Words } from './Words'

export function Languages() {
  const t = useCopy()
  const site = useContext(SiteLanguage)
  const [open, setOpen] = useState<Lang>()
  const [level, setLevel] = useState(0)
  const running = useRef<AbortController>(undefined)
  useEffect(() => () => running.current?.abort(), [])

  const hear = (l: Lang) => {
    running.current?.abort()
    running.current = new AbortController()
    setOpen(l)
    play(`reply-${l}`, running.current.signal, setLevel).catch(() => {})
  }
  return (
    <section className="languages">
      <header>
        <h2>{t.languagesTitle}</h2>
        <p className="soft">{t.languagesBody}</p>
      </header>
      <ul>
        {codes.map((l) => (
          <li key={l} className={open === l ? 'open' : undefined}>
            <button type="button" onClick={() => hear(l)}>
              <span className="name" style={open === l ? { fontWeight: 500 + level * 350 } : undefined}>{languages[l][site]}</span>
              <span className="soft">{languages[l].mb ? t.adds(languages[l].mb) : t.included}</span>
            </button>
            <AnimatePresence initial={false}>
              {open === l && (
                <motion.div initial={{ height: 0 }} animate={{ height: 'auto' }} exit={{ height: 0 }} transition={{ type: 'spring', duration: 0.45, bounce: 0 }}>
                  <Words className="spoken" text={languages[l].reply} lang={l} seconds={1} />
                </motion.div>
              )}
            </AnimatePresence>
          </li>
        ))}
      </ul>
    </section>
  )
}
