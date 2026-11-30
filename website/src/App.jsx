import { useCallback, useEffect, useRef, useState } from 'react'
import Changelog from './components/Changelog.jsx'
import { AnnounceBar, RELEASE_PATH, SiteFooter, TopBar } from './components/Chrome.jsx'
import Words from './components/Words.jsx'
import HighlightSlider from './components/HighlightSlider.jsx'
import Segments from './components/Segments.jsx'
import { HomeHero, HomeShowcase } from './pages/Release601.jsx'
import { GLYPHS } from './components/Features.jsx'
import './home.css'
import {
  ABOUT_FACTS,
  APK_URL,
  FEATURES,
  OPEN_FACTS,
  REPO,
  VERSION,
} from './content.js'
import { useHeroScroll, useReveals } from './hooks.js'
import { Link } from './router.jsx'
import { LATEST_RELEASE } from './releases.js'

/** Screens from the 1.0.405 build, taken on a phone. */
const SHOT_405 = {
  artist: { src: '/shots/405-artist.jpg', alt: 'Sabrina Carpenter’s artist page: her portrait full bleed, Play between follow and shuffle, the latest album, then Top songs.' },
  settings: { src: '/shots/405-settings.jpg', alt: 'Library: the Exhale card, then playlists, artists, albums and songs as grouped glass tables.' },
}

/** Screens from the 1.0.506 build, taken on a phone. */
const SHOT_506 = {
  home: { src: '/shots/601-phone-home.jpg', alt: 'Home in 1.0.601: Top Picks for You, the mini player above the glass tab bar.' },
  lyrics: { src: '/shots/601-phone-lyrics.jpg', alt: 'Word-synced lyrics for Sugar Talking, the sung words lit, Hi-Res Lossless under the progress bar.' },
  about: { src: '/shots/601-phone-about.jpg', alt: 'About: the Exhale 1.0.601 card over the GTA VI artwork, saying Exhale is up to date.' },
}

const SECTIONS = [
  { id: 'overview', label: 'Overview' },
  { id: 'highlights', label: 'Highlights' },
  { id: 'connect', label: 'Connect' },
  { id: 'watch', label: 'Watch' },
  { id: 'features', label: 'Features' },
  { id: 'download', label: 'Download' },
]

/* ------------------------------------------------------------------ bars */

function Bars({ active, onSelect }) {
  return (
    <>
      {/* Three tiers, narrowing as they go: the release strip is news, the
          topbar is the project, and the floating segmented capsule is this page. */}
      <AnnounceBar />
      <TopBar />

      <div className="segbar">
        <Segments items={SECTIONS} active={active} onSelect={onSelect} />
      </div>
    </>
  )
}

/* ------------------------------------------------------------ highlights */

/**
 * "Get the highlights." The release in a row of tall tiles you swipe through:
 * a sentence at the top of each, its lead in white, and the screen it is about
 * rising out of the bottom. Arrows and dots underneath, as on Apple's pages.
 */
const HIGHLIGHTS = [
  { shot: SHOT_506.home, lead: 'Home leads with what you play.', rest: 'Top Picks for You, learned from your own listening, with the mini player above the glass dock.' },
  { shot: { src: '/shots/601-phone-player.jpg', alt: 'The player in 1.0.601: the cover across the top, its colours washing into the controls, Hi-Res Lossless under the bar.' }, lead: 'A player rebuilt around the cover.', rest: 'The artwork washes into the controls, and Hi-Res is told apart from Lossless.' },
  { shot: SHOT_506.lyrics, lead: 'Lyrics land on the word.', rest: 'The line being sung lights up as it is sung, from every source Exhale for Windows asks.' },
  { shot: SHOT_506.about, lead: 'Dressed for the icon you pick.', rest: 'With the GTA VI icon, the About card wears its artwork too.' },
  { shot: { src: '/shots/601-phone-update.jpg', alt: 'Software Update over the GTA VI artwork: Exhale 1.0.601 is up to date.' }, lead: 'It updates itself.', rest: 'Check, download and install without leaving the app, and keep everything you had.' },
]

/* ------------------------------------------------------------------ film */

function CopyCodeBlock({ text, children }) {
  const [copied, setCopied] = useState(false)
  const onCopy = () => {
    if (navigator?.clipboard?.writeText) {
      navigator.clipboard.writeText(text).then(() => {
        setCopied(true)
        setTimeout(() => setCopied(false), 2200)
      }).catch(() => {})
    }
  }

  return (
    <div className="code-wrap">
      <pre className="code">{children}</pre>
      <button
        type="button"
        className="code-copy-btn"
        onClick={onCopy}
        aria-label="Copy build commands to clipboard"
      >
        {copied ? (
          <>
            <svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12" /></svg>
            <span>Copied!</span>
          </>
        ) : (
          <>
            <svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2" /><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" /></svg>
            <span>Copy</span>
          </>
        )}
      </button>
    </div>
  )
}

export default function App() {
  const [section, setSection] = useState(0)
  const [notes, setNotes] = useState(false)

  useEffect(() => {
    const scrollParam = new URLSearchParams(window.location.search).get('scroll')
    if (scrollParam) {
      window.scrollTo(0, parseInt(scrollParam, 10))
    }
  }, [])

  // Stable, because the sheet's effect takes it as a dependency and a fresh
  // identity every render would tear the scroll lock down and rebuild it.
  const closeNotes = useCallback(() => setNotes(false), [])
  const openNotes = useCallback(() => setNotes(true), [])

  useReveals()
  useHeroScroll()

  // Scroll spy: the capsule tracks where you are, not only where you clicked.
  //
  // Clicks need a lock. Smooth-scrolling from Overview to Download crosses
  // every section between them and the capsule stutters through four positions
  // before landing, which reads as broken animation. So a click names its
  // destination and everything else is ignored until that destination arrives.
  const pending = useRef(null)

  useEffect(() => {
    if (!('IntersectionObserver' in window)) return
    const io = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (!entry.isIntersecting) return
          if (pending.current) {
            if (entry.target.id !== pending.current) return
            pending.current = null
          }
          const index = SECTIONS.findIndex((s) => s.id === entry.target.id)
          if (index >= 0) setSection(index)
        })
      },
      { rootMargin: '-45% 0px -50% 0px', threshold: 0 },
    )
    SECTIONS.forEach(({ id }) => {
      const node = document.getElementById(id)
      if (node) io.observe(node)
    })
    return () => io.disconnect()
  }, [])

  // The lock always expires, or a destination that never arrives (an anchor
  // already on screen, an interrupted scroll) would leave the spy deaf.
  const goToSection = (index) => {
    pending.current = SECTIONS[index]?.id ?? null
    setSection(index)
    window.setTimeout(() => {
      pending.current = null
    }, 1400)
  }

  return (
    <div id="top">
      <Bars active={section} onSelect={goToSection} />

      <main className="home">
        <div className="ambient-mesh" aria-hidden="true">
          <div className="ambient-orb ambient-orb-1" />
          <div className="ambient-orb ambient-orb-2" />
          <div className="ambient-orb ambient-orb-3" />
        </div>
        <HomeHero
          release={LATEST_RELEASE}
          kicker={<Link to={RELEASE_PATH}>New in Exhale {LATEST_RELEASE.version}</Link>}
          actions={
            <>
              <a className="r6-btn" href={APK_URL}>Download for Android</a>
              <Link className="r6-btn r6-btn-ghost" to={RELEASE_PATH}>What’s new in {LATEST_RELEASE.version}</Link>
            </>
          }
        />
        <HighlightSlider
          items={HIGHLIGHTS}
          title={<>Get the highlights.</>}
        />

        <HomeShowcase release={LATEST_RELEASE} />

        <section className="r6 r6-feats" id="features">
          <header className="r6-sec-head">
            <h2 className="r6-h2">And everything else.</h2>
            <p className="r6-lede">The rest of what Exhale does, on every phone it runs on.</p>
          </header>
          <div className="r6-featgrid">
            {FEATURES.map((f, i) => (
              <article className={`ft6 ${i < 2 ? 'ft6-big' : ''} ${i >= FEATURES.length - 2 ? 'ft6-wide' : ''}`} key={f.title} style={{ '--card': `url('/hero/601-card-${(i % 6) + 1}.jpg')` }}>
                <span className="ft6-glyph" aria-hidden="true">
                  <svg viewBox="0 0 24 24" width="26" height="26">{GLYPHS[f.glyph]}</svg>
                </span>
                <h3>{f.title}</h3>
                <p>{f.body}</p>
              </article>
            ))}
          </div>
        </section>

        <section className="finale shell" id="download">
          <div className="getit">
            <div className="getit-ribbon" aria-hidden="true" />
            <img className="getit-icon reveal" src="/logo.png" alt="Exhale app icon" width="96" height="96" />
            <h2 className="headline">
              <Words text="Put it on your phone." accent={2} />
            </h2>
            <p className="lede reveal" style={{ '--d': '160ms' }}>
              One APK for Android 8.0 and later, the watch app inside it. No account, no ads, nothing
              phoning home, and no store deciding whether you may have it.
            </p>

            <div className="btnrow reveal" style={{ '--d': '240ms' }}>
              <a className="btn" href={APK_URL} target="_blank" rel="noreferrer">
                Download v{VERSION}
              </a>
              <button type="button" className="btn btn-ghost" onClick={openNotes}>
                What&rsquo;s new
              </button>
            </div>

            {/* Two documents, and the difference is length. The sheet is four
                groups and a sentence each, for someone deciding. This is the
                long read, for someone who has already decided. */}
            <Link className="textlink getit-read" to={RELEASE_PATH}>
              Read the full {VERSION} release notes <i>&rsaquo;</i>
            </Link>

            <dl className="facts reveal" style={{ '--d': '300ms' }}>
              {ABOUT_FACTS.map((fact) => (
                <div key={fact.label}>
                  <dt>{fact.label}</dt>
                  <dd>{fact.value}</dd>
                </div>
              ))}
            </dl>
          </div>

          <div className="open">
            <div className="open-copy reveal">
              <p className="ft-kicker">Open source</p>
              <h3 className="ft-title">Yours to read. Yours to compile.</h3>
              <dl className="open-facts">
                {OPEN_FACTS.map((fact) => (
                  <div key={fact.value}>
                    <dt>{fact.value}</dt>
                    <dd>{fact.body}</dd>
                  </div>
                ))}
              </dl>
            </div>
            <div className="open-build reveal" style={{ '--d': '90ms' }}>
              <p className="ft-kicker">Build it yourself</p>
              <CopyCodeBlock text={`git clone ${REPO}.git\ncd exhale\n./gradlew assembleUniversalDebug`}>
                <b>git</b> clone {REPO}.git{'\n'}
                <b>cd</b> exhale{'\n'}
                <b>./gradlew</b> assembleUniversalDebug
              </CopyCodeBlock>
              <p className="subnote">
                Sideloading asks for permission once; the app checks GitHub for
                its own updates after that.
              </p>
            </div>
          </div>
        </section>
      </main>

      <SiteFooter onNotes={openNotes} />


      <Changelog open={notes} onClose={closeNotes} />
    </div>
  )
}
