export const Sound = ({ on }: { on: boolean }) => (
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5z" fill="currentColor" />
    {on ? <path d="M15.500 9a4.200 4.200 0 0 1 0 6M18 6.500a7.800 7.800 0 0 1 0 11" /> : <path d="m16 9.5 5 5m0-5-5 5" />}
  </svg>
)
export const Plane = () => (
  <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden>
    <path d="M21 15.5v-2l-7.5-4.7V3.500a1.500 1.500 0 0 0-3 0v5.300L3 13.500v2l7.5-2.300v5.200L8.500 20v1.500l3.500-1 3.500 1V20l-2-1.600v-5.200z" />
  </svg>
)
