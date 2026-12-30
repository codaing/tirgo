import { Switch } from '@base-ui/react/switch'
import { AnimatePresence, motion } from 'motion/react'
import { useState } from 'react'
import { useCopy } from '../copy'
import { Plane } from './icons'

/** The point of the switch is that nothing happens. */
export function Offline() {
  const t = useCopy()
  const [off, setOff] = useState(false)
  return (
    <section className="offline">
      <h2>
        {t.offline[0]}
        <br />
        <span className="soft">{t.offline[1]}</span>
      </h2>
      <div>
        <label className="airplane">
          <Plane />
          <span>{t.airplane}</span>
          <Switch.Root checked={off} onCheckedChange={setOff} className="switch"><Switch.Thumb className="thumb" /></Switch.Root>
        </label>
        <div className="live" role="status">
          <i />
          <AnimatePresence mode="wait" initial={false}>
            <motion.span key={String(off)} initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: 0.15 }}>
              {off ? t.still : t.online}
            </motion.span>
          </AnimatePresence>
        </div>
        <p className="soft">{t.offlineBody}</p>
      </div>
    </section>
  )
}
