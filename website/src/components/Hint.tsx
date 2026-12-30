import { motion, useReducedMotion } from 'motion/react'

/** A note in pen beside the sound button. It sits inside the button, so tapping the note works too. */
export function Hint({ children }: { children: string }) {
  const still = useReducedMotion()
  const draw = (delay: number, duration: number) => ({
    initial: still ? false : { pathLength: 0, opacity: 0 },
    animate: { pathLength: 1, opacity: 1 },
    transition: { pathLength: { delay, duration, ease: 'easeInOut' as const }, opacity: { delay, duration: 0.01 } },
  })
  return (
    <motion.span className="hint" aria-hidden exit={{ opacity: 0 }} transition={{ duration: 0.2 }}>
      <svg viewBox="0 0 64 48" fill="none" stroke="currentColor" strokeWidth="2.8" strokeLinecap="round" strokeLinejoin="round">
        <motion.path d="M61 9C50 3 35 8 34 18c-1 9 11 10 11 2 0-9-20-6-39 13" {...draw(1.3, 0.7)} />
        <motion.path d="M9 19c-1 5-2 10-4 15 5-1 10-1 16 1" {...draw(2, 0.3)} />
      </svg>
      <motion.em initial={still ? false : { opacity: 0 }} animate={{ opacity: 1 }} transition={{ delay: 1, duration: 0.4 }}>{children}</motion.em>
    </motion.span>
  )
}
