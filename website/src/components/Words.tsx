import { motion } from 'motion/react'
import { direction, type Lang } from '../languages'

/** Words appear one after another, as in the app. `seconds` spreads them over a recording. */
export function Words({ text, lang, seconds = 0.5, className }: { text: string; lang: Lang; seconds?: number; className?: string }) {
  const words = text.split(' ')
  return (
    <p className={className} lang={lang} dir={direction(lang)}>
      {words.map((word, i) => (
        <motion.span key={i} initial={{ opacity: 0, filter: 'blur(6px)' }} animate={{ opacity: 1, filter: 'blur(0px)' }}
          transition={{ duration: 0.45, delay: (i / words.length) * seconds }}>
          {word}{' '}
        </motion.span>
      ))}
    </p>
  )
}
