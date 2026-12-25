import { lazy, Suspense, useCallback, useEffect, useRef, useState } from 'react'
import { AnnounceBar, RELEASE_PATH, SiteFooter, TopBar } from './components/Chrome.jsx'
import Dock, { DOCK_TABS } from './components/Dock.jsx'
import Features from './components/Features.jsx'
import Words from './components/Words.jsx'
import HighlightSlider from './components/HighlightSlider.jsx'
import Segments from './components/Segments.jsx'
import Phone from './components/Phone.jsx'
import KeyHero from './components/KeyHero.jsx'
import {
  GlassIcon,
  LibraryIcon,
  NextIcon,
  PaletteIcon,
  PauseIcon,
  PlayIcon,
} from './icons.jsx'
import './home.css'
import {
  ABOUT_FACTS,
  APK_URL,
  FEATURES,
  LYRICS_VIDEO,
  OPEN_FACTS,
  REPO,
  SHOT,
  SHOTS,
  VERSION,
} from './content.js'
import { APK_710_URL, VERSION_710 } from './release710.js'
import { useHeroScroll, useOnScreen, useReveals, prefersReducedMotion } from './hooks.js'
import { Link } from './router.jsx'

const Changelog = lazy(() => import('./components/Changelog.jsx'))

const shot710 = (name, alt) => ({ src: `/shots/710-${name}.webp`, alt })

/** 1.0.710 in Fruitcake, captured on a phone. */
const SHOT_710 = {
  vinyl: shot710('vinyl', 'The Espresso player: a clear record full of red and green glitter under a brass tonearm.'),
  immersive: shot710('immersive', 'The Immersive player, the cover running into the controls in its own colours.'),
  lyrics: shot710('lyrics', 'Lyrics with the line being sung lit word by word.'),
  design: shot710('design', 'The Player Design page, previewing the Immersive player.'),
  album: shot710('album', 'The fruitcake album page, its cover filling the top of the screen.'),
  library: shot710('library', 'The Library: a listening card above playlists, artists, albums and songs.'),
  about: shot710('about', 'The About page with the frosted Exhale logo.'),
}

const SECTIONS = [
  { id: 'overview', label: 'Overview' },
  { id: 'highlights', label: 'Highlights' },
  { id: 'film', label: 'Ultra fluid' },
  { id: 'lyrics', label: 'Lyrics' },
  { id: 'design', label: 'Design' },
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
  { shot: SHOT_710.vinyl, lead: 'Your song, on a turntable.', rest: 'Espresso turns the cover into a record, with an arm that follows the song across it.' },
  { shot: SHOT_710.lyrics, lead: 'Lyrics land on the word.', rest: 'The line being sung lights up as it is sung, and the rest fall out of focus.' },
  { shot: SHOT_710.design, lead: 'Pick the player you like.', rest: 'Five designs with a live preview of each. Nothing changes until you tap Apply.' },
  { shot: SHOT_710.album, lead: 'Albums wear their cover.', rest: 'The artwork runs edge to edge and colours the page, with Lossless marked under the title.' },
  { shot: SHOT_710.library, lead: 'Everything you keep, in one place.', rest: 'Your month in music on a card, then playlists, albums, songs and your own files.' },
  { shot: SHOT_710.about, lead: 'Dressed for the holidays.', rest: 'Fruitcake brings dotted snowflakes, its own icon and an About card to match.' },
]

/* ------------------------------------------------------------------ film */

/**
 * "Ultra fluid." The 1.0.405 film, as ColorOS's "smooth to the touch" section
 * shows its own: the title over a framed card, and as the page scrolls the
 * card grows — wider, square-cornered — until the film fills the window and
 * holds there a moment before the page moves on.
 *
 * Scroll-linked through one custom property written from a rAF-throttled
 * handler, so scrolling never re-renders React. Plays muted while on screen.
 */
function Film({ running }) {
  const section = useRef(null)
  const video = useRef(null)
  const live = useOnScreen(section, '240px 0px')

  useEffect(() => {
    const node = section.current
    if (!node) return undefined
    const reduced = prefersReducedMotion()
    let frame = 0
    let travel = 1
    let nodeTop = 0
    const measure = () => {
      const rect = node.getBoundingClientRect()
      nodeTop = window.scrollY + rect.top
      travel = Math.max(1, (rect.height - window.innerHeight) * 0.55)
    }
    const apply = () => {
      frame = 0
      const dist = window.scrollY - nodeTop
      const p = reduced ? 1 : Math.min(1, Math.max(0, dist / travel))
      node.style.setProperty('--film', p.toFixed(4))
    }
    const onScroll = () => {
      if (!frame) frame = requestAnimationFrame(apply)
    }
    const onResize = () => {
      measure()
      apply()
    }
    measure()
    apply()
    window.addEventListener('scroll', onScroll, { passive: true })
    window.addEventListener('resize', onResize)
    return () => {
      window.removeEventListener('scroll', onScroll)
      window.removeEventListener('resize', onResize)
      if (frame) cancelAnimationFrame(frame)
    }
  }, [])

  useEffect(() => {
    const v = video.current
    if (!v) return
    if (live && running) v.play().catch(() => {})
    else v.pause()
  }, [live, running])

  const watch = () => {
    const v = video.current
    if (!v) return
    v.currentTime = 0
    v.play().catch(() => {})
    v.requestFullscreen?.().catch(() => {})
  }

  return (
    <section className="film" id="film" ref={section}>
      <div className="film-stick">
        <div className="film-head">
          <p className="film-kicker">The system runs smoothly</p>
          <h2 className="film-title">
            Ultra fluid. <span className="gold">Knows your music.</span>
          </h2>
        </div>
        <div className="film-frame">
          <video
            ref={video}
            src="/media/film-710-velvet.mp4"
            poster="/710/film-velvet.webp"
            muted
            loop
            playsInline
            preload="metadata"
            aria-label="The Velvet Winter, the Exhale 1.0.710 film."
          />
          <button type="button" className="film-watch" onClick={watch}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5.5v13l11-6.5z" /></svg>
            Watch the film
          </button>
        </div>
      </div>
    </section>
  )
}

/* ------------------------------------------------------------------ tour */

/**
 * Lyrics, as one wide panel.
 *
 * The claim is entirely in the timing, so this is the one place on the page
 * that plays the recording rather than showing a still — and it plays only
 * while the panel is on screen and the page has not been paused.
 */
function LyricsPanel({ running }) {
  const ref = useRef(null)
  const live = useOnScreen(ref, '220px 0px')

  return (
    <section className="tour-lyrics reveal" id="lyrics" ref={ref}>
      <div className="tour-copy">
        <div className="live-pill" aria-label="Live synced playback indicator">
          <span className="eq-bars" aria-hidden="true">
            <span className="eq-bar" />
            <span className="eq-bar" />
            <span className="eq-bar" />
            <span className="eq-bar" />
          </span>
          <span>Live Synced Audio</span>
        </div>
        <p className="kicker">Lyrics</p>
        <h2 className="headline">
          Every word, <span className="gold">on time.</span>
        </h2>
        <p className="lede">
          Synced lyrics that light a word at a time, with the lines you have
          not reached falling out of focus behind them. Matched on title and
          artist, not duration alone — this song’s words, not a same-length
          stranger’s.
        </p>
        <p className="tour-note">A screen recording of the shipping build, at normal speed.</p>
      </div>
      <div className="tour-lyrics-device">
        <Phone shots={SHOTS} index={SHOT.lyrics} video={{ ...LYRICS_VIDEO, on: true, running: running && live }} />
      </div>
    </section>
  )
}

/**
 * A tile with a real screen rising out of its bottom edge.
 *
 * No device frame: at this size a frame is a border around a screenshot that
 * spends its pixels on bezel. The screen is cropped by the tile instead, so it
 * reads as the app coming up through the page rather than a picture of a
 * phone lying on it.
 */
const handleCardMouseEnter = (e) => {
  e.currentTarget._cachedRect = e.currentTarget.getBoundingClientRect()
}

const handleCardSpotlight = (e) => {
  let rect = e.currentTarget._cachedRect
  if (!rect) {
    rect = e.currentTarget.getBoundingClientRect()
    e.currentTarget._cachedRect = rect
  }
  e.currentTarget.style.setProperty('--card-mx', `${(e.clientX - rect.left).toFixed(1)}px`)
  e.currentTarget.style.setProperty('--card-my', `${(e.clientY - rect.top).toFixed(1)}px`)
}

const DOCK_MOODS = [
  { id: 'cover', label: 'Cover wash' },
  { id: 'gold', label: 'Gold ribbons' },
  { id: 'dusk', label: '601 Dusk' },
]

const DOCK_TRACKS = [
  { title: 'because i liked a boy', artist: 'Sabrina Carpenter', art: '/hero/601-card-1.jpg' },
  { title: 'Go Go Juice', artist: 'Sabrina Carpenter', art: '/hero/601-card-3.jpg' },
  { title: 'Tears', artist: 'Sabrina Carpenter', art: '/hero/601-card-2.jpg' },
]

function ShotTile({ kicker, Icon, title, body, shot, crop = 'top', aura = 'gold', delay = 0 }) {
  return (
    <article
      className="ft reveal"
      data-aura={aura}
      style={{ '--d': `${delay}ms` }}
      onMouseEnter={handleCardMouseEnter}
      onMouseMove={handleCardSpotlight}
    >
      <div className="ft-copy">
        <p className="ft-kicker">
          {Icon ? <span className="ft-kicker-icon" aria-hidden="true"><Icon /></span> : null}
          <span>{kicker}</span>
        </p>
        <h3 className="ft-title">{title}</h3>
        <p className="ft-body">{body}</p>
      </div>
      <div className="ft-shot" data-crop={crop}>
        <div className="ft-phone">
          <div className="ft-phone-screen">
            <div className="ft-phone-camera" aria-hidden="true" />
            <div className="ft-phone-glare" aria-hidden="true" />
            <img
              src={shot.src}
              alt={shot.alt}
              width="895"
              height="2000"
              loading="lazy"
              decoding="async"
            />
          </div>
        </div>
      </div>
    </article>
  )
}

function Design() {
  const [dock, setDock] = useState(0)
  const [mood, setMood] = useState('cover')
  const [trackIdx, setTrackIdx] = useState(0)
  const [playing, setPlaying] = useState(true)
  const track = DOCK_TRACKS[trackIdx]

  return (
    <section className="tour-design shell" id="design">
      <div className="tour-head">
        <p className="kicker reveal">Design</p>
        <h2 className="headline reveal" style={{ '--d': '80ms' }}>
          Built like the phone
          <br />
          <span className="gold">it runs on.</span>
        </h2>
        <p className="lede tour-design-lede reveal" style={{ '--d': '150ms' }}>
          Refracting liquid glass, artwork that tints every control, and hardware
          proportions matched to the screen in your hand.
        </p>
      </div>

      <div className="ft-grid">
        {/* The one tile you can put your hands on: the dock is rebuilt in
            markup rather than photographed, over real moving surfaces so its
            blur and rim refraction prove themselves in real time. */}
        <article
          className="ft ft-wide reveal"
          data-aura="gold"
          onMouseEnter={handleCardMouseEnter}
          onMouseMove={handleCardSpotlight}
        >
          <div className="ft-copy">
            <p className="ft-kicker">
              <span className="ft-kicker-icon" aria-hidden="true"><GlassIcon /></span>
              <span>The material</span>
            </p>
            <h3 className="ft-title">Liquid glass, not a picture of one.</h3>
            <p className="ft-body">
              The dock, the mini player and the sheets blur what is actually
              behind them and bend it at the rim, every frame. Drag the
              capsule — it stretches as it travels and overshoots before it settles.
            </p>
            <div className="dock-moods" role="group" aria-label="Surface behind the glass">
              {DOCK_MOODS.map((m) => (
                <button
                  key={m.id}
                  type="button"
                  className="dock-mood-btn"
                  aria-pressed={mood === m.id}
                  onClick={() => setMood(m.id)}
                >
                  {m.label}
                </button>
              ))}
            </div>
          </div>

          <div className="dock-demo ft-dock" data-mood={mood}>
            <div className="dock-demo-scene" aria-hidden="true">
              <div className="dock-demo-glow" />
              <div className="dock-demo-feed">
                <div className="dock-demo-tile">
                  <img src="/hero/601-card-1.jpg" alt="" />
                  <div>
                    <b>Man’s Best Friend</b>
                    <span>Sabrina Carpenter · 2025</span>
                  </div>
                </div>
                <div className="dock-demo-tile">
                  <img src="/hero/601-card-3.jpg" alt="" />
                  <div>
                    <b>Top Picks for You</b>
                    <span>Hi-Res Lossless · 24-bit</span>
                  </div>
                </div>
                <div className="dock-demo-tile">
                  <img src="/hero/601-card-2.jpg" alt="" />
                  <div>
                    <b>Short n’ Sweet</b>
                    <span>12 songs · Offline ready</span>
                  </div>
                </div>
              </div>
            </div>

            <div className="dock-demo-stack">
              <div className="dock-demo-mini glass" data-playing={playing}>
                <img className="dock-demo-cover" src={track.art} alt="" width="38" height="38" />
                <div className="dock-demo-track">
                  <b>{track.title}</b>
                  <span>{track.artist}</span>
                </div>
                <button
                  type="button"
                  className="dock-demo-mini-btn"
                  aria-label={playing ? 'Pause preview' : 'Play preview'}
                  onClick={() => setPlaying((p) => !p)}
                >
                  {playing ? <PauseIcon /> : <PlayIcon />}
                </button>
                <button
                  type="button"
                  className="dock-demo-mini-btn"
                  aria-label="Next track"
                  onClick={() => setTrackIdx((i) => (i + 1) % DOCK_TRACKS.length)}
                >
                  <NextIcon />
                </button>
              </div>

              <Dock active={dock} onSelect={setDock} withSearch={false} />

              <div className="dock-demo-meta">
                <span>Drag capsule or tap tabs</span>
                <b>{DOCK_TABS[dock]?.label}</b>
              </div>
            </div>
          </div>
        </article>

        <ShotTile
          kicker="Color"
          Icon={PaletteIcon}
          title="The song brings its own color."
          body="The player takes its palette from the cover, with the artwork filling the screen behind the controls."
          shot={SHOT_710.immersive}
          crop="top"
          aura="amber"
        />
        <ShotTile
          kicker="Player"
          Icon={PlayIcon}
          title="A record with an arm that moves."
          body="Espresso puts the song on a turntable, and the needle follows it from the first groove to the last."
          shot={SHOT_710.vinyl}
          aura="rose"
          delay={90}
        />
        <ShotTile
          kicker="Albums"
          Icon={PaletteIcon}
          title="Albums wear their cover."
          body="The artwork runs edge to edge and colours the page, with Lossless marked under the title."
          shot={SHOT_710.album}
          aura="gold"
        />
        <ShotTile
          kicker="Library"
          Icon={LibraryIcon}
          title="One material, everywhere."
          body="Glass cards over dotted snowflakes, hairlines inset to the label, and a glyph on every row."
          shot={SHOT_710.library}
          aura="crimson"
          delay={90}
        />
      </div>
    </section>
  )
}

/* ------------------------------------------------------------------ page */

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
  const [ambient, setAmbient] = useState(!prefersReducedMotion())
  const [section, setSection] = useState(0)
  const [notes, setNotes] = useState(false)
  const [notesMounted, setNotesMounted] = useState(false)

  useEffect(() => {
    const scrollParam = new URLSearchParams(window.location.search).get('scroll')
    if (scrollParam) {
      window.scrollTo(0, parseInt(scrollParam, 10))
    }
  }, [])

  // Stable, because the sheet's effect takes it as a dependency and a fresh
  // identity every render would tear the scroll lock down and rebuild it.
  const closeNotes = useCallback(() => setNotes(false), [])
  const openNotes = useCallback(() => {
    setNotesMounted(true)
    setNotes(true)
  }, [])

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
        <KeyHero
          id="overview"
          version="710"
          fullVersion={VERSION_710}
          line="The Holiday Update."
          title="The Holiday Update."
          body="The Fruitcake theme, the Espresso record player, clean audio at full volume and stricter lyrics. Open source, for Android 8.0 and newer."
          primary={
            <a className="kh-pill kh-pill-primary" href={APK_710_URL} target="_blank" rel="noreferrer">
              Download Exhale
            </a>
          }
          secondary={
            <Link className="kh-pill kh-pill-secondary" to="/710">
              What’s new ›
            </Link>
          }
        />
        <HighlightSlider
          items={HIGHLIGHTS}
          title={<>Get the <span className="gold">highlights.</span></>}
        />

        <Film running={ambient} />

        <div className="tour shell">
          <LyricsPanel running={ambient} />
        </div>

        <Design />

        <section className="tour-features shell" id="features">
          <h2 className="bigtitle">
            <Words text="And everything else." accent={2} />
          </h2>
          <Features items={FEATURES} />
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

      {notesMounted ? (
        <Suspense fallback={null}>
          <Changelog open={notes} onClose={closeNotes} />
        </Suspense>
      ) : null}
    </div>
  )
}
