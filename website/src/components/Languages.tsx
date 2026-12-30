import { AnimatePresence, motion } from 'motion/react'
import { useContext, useEffect, useMemo, useRef, useState } from 'react'
import { play } from '../audio'
import { SiteLanguage, useCopy } from '../copy'
import { all, direction, letters, replies } from '../languages'

export function Languages() {
  const t = useCopy()
  const site = useContext(SiteLanguage)
  const names = useMemo(() => new Intl.DisplayNames([site], { type: 'language' }), [site])
  const [open, setOpen] = useState<string>()
  const running = useRef<AbortController>(undefined)
  useEffect(() => () => running.current?.abort(), [])

  const hear = (l: string) => {
    running.current?.abort()
    running.current = new AbortController()
    setOpen(l)
    play(`reply-${l}`, running.current.signal, () => {}).catch(() => {})
  }
  return (
    <section className="languages">
      <header>
        <h2>{t.languagesTitle}</h2>
        <p className="soft">{t.languagesBody}</p>
      </header>
      <div>
        <AnimatePresence mode="wait" initial={false}>
          <motion.p key={open ?? ''} className={open ? 'spoken' : 'spoken soft'} lang={open} dir={open && direction(open)} aria-live="polite"
            initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.18 }}>
            {open ? replies[open] : t.tapLanguage}
          </motion.p>
        </AnimatePresence>
        <ul>
          {all.map((l) => {
            const label = <>
              {letters[l] ? <span className="flag" lang={l} aria-hidden="true">{letters[l]}</span>
                : <img className="flag" src={`${import.meta.env.BASE_URL}flags/${l}.webp`} alt="" width="26" height="26" loading="lazy" />}
              {names.of(l)}
            </>
            return <li key={l}>{replies[l] ? <button type="button" className={open === l ? 'open' : undefined} onClick={() => hear(l)}>{label}</button> : <span>{label}</span>}</li>
          })}
        </ul>
      </div>
    </section>
  )
}
