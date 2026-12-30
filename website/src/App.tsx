import { MotionConfig, motion } from 'motion/react'
import { useEffect, useState } from 'react'
import { Demo } from './components/Demo'
import { Languages } from './components/Languages'
import { Offline } from './components/Offline'
import { copy, type Site, SiteLanguage } from './copy'

const REPO = 'https://github.com/thewh1teagle/tirgo'
const APK = `${REPO}/releases/latest/download/tirgo.apk`
const asset = (name: string) => import.meta.env.BASE_URL + name

const saved = () => { try { return localStorage.getItem('language') } catch { return null } }
const preferred = (): Site => {
  const l = saved() ?? navigator.language
  return /^(he|iw)/.test(l) ? 'he' : 'en'
}

export function App() {
  const [site, setSite] = useState(preferred)
  const t = copy[site]
  useEffect(() => {
    document.documentElement.lang = site
    document.documentElement.dir = t.dir
  }, [site, t])
  const change = () => {
    const next = site === 'en' ? 'he' : 'en'
    setSite(next)
    try { localStorage.setItem('language', next) } catch { /* private window */ }
  }

  return (
    <SiteLanguage value={site}>
      <MotionConfig reducedMotion="user">
        <nav>
          <a className="brand" href={asset('')}><img src={asset('mark.svg')} alt="" width="28" height="28" />Tirgo</a>
          <button type="button" onClick={change} lang={site === 'en' ? 'he' : 'en'}>{t.other}</button>
          <a href={REPO}>GitHub</a>
        </nav>
        <main key={site}>
          <section className="hero">
            <div>
              <h1>
                {t.title.map((line, i) => (
                  <motion.span key={line} initial={{ opacity: 0, y: 24, filter: 'blur(10px)' }} animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
                    transition={{ duration: 0.8, delay: i * 0.35, ease: [0.2, 0.8, 0.2, 1] }}>{line}</motion.span>
                ))}
              </h1>
              <p className="lead">{t.lead}</p>
              <div className="actions">
                <a className="button" href={APK}>{t.download}</a>
                <a className="quiet" href={REPO}>{t.source}</a>
              </div>
            </div>
            <Demo />
          </section>
          <Offline />
          <section className="ways">
            <figure>
              <img src={asset(`listen-${site}.webp`)} alt="" width="720" height="1554" loading="lazy" />
              <figcaption><h3>{t.listenTitle}</h3><p className="soft">{t.listenBody}</p></figcaption>
            </figure>
            <figure>
              <img src={asset(`hold-${site}.webp`)} alt="" width="720" height="1554" loading="lazy" />
              <figcaption><h3>{t.holdTitle}</h3><p className="soft">{t.holdBody}</p></figcaption>
            </figure>
          </section>
          <Languages />
          <section className="end">
            <h2>{t.endTitle}</h2>
            <a className="button" href={APK}>{t.download}</a>
            <p className="soft">{t.needs}</p>
          </section>
        </main>
        <footer>
          <span>Tirgo</span>
          <a href={REPO}>GitHub</a>
          <a href={`${REPO}/tree/main/docs`}>{t.docs}</a>
          <a href={`${REPO}/blob/main/docs/CREDITS.md`}>{t.credits}</a>
        </footer>
      </MotionConfig>
    </SiteLanguage>
  )
}
