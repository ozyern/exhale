import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { ALL_RELEASES, releasePath } from '../releases.js'
import { Link } from '../router.jsx'
import {
  AUDIO_POINTS_703,
  CHANGELOG_703,
  CODE_703,
  DESKTOP_MODES_703,
  EIGHT_UPGRADES_703,
  MEASURED_NUMBERS_703,
  MEDIA_703,
  RELEASE_ASSETS_703,
  RELEASE_TAG_703_URL,
  RELEASES_URL,
  REPO_URL,
  SHOTS_703,
  THEME_PREVIEW_SCREENS,
  VERSION_703,
} from '../release703.js'
import '../exhale703.css'

const SURFACE_KEY = 'exhale-703-surface'

const NAV_LINKS = [
  { id: 'film', label: 'Film' },
  { id: 'theme', label: 'Theme' },
  { id: 'audio', label: 'Audio' },
  { id: 'desktop', label: 'Desktop' },
  { id: 'lyrics', label: 'Lyrics' },
  { id: 'upgrades', label: 'More' },
  { id: 'changelog', label: 'Changelog' },
]

const SPY_IDS = ['film', 'theme', 'audio', 'desktop', 'cinema', 'lyrics', 'upgrades', 'get', 'changelog']

const LOG_FILTERS = [
  { id: 'all', label: 'All' },
  { id: 'mobile', label: 'Mobile' },
  { id: 'desktop', label: 'Desktop' },
  { id: 'audio', label: 'Audio' },
  { id: 'engine', label: 'Core' },
]

const CAT_META = {
  mobile: { label: 'Mobile', color: '#38d67e' },
  desktop: { label: 'Desktop', color: '#f0b84e' },
  audio: { label: 'Audio', color: '#f59e42' },
  engine: { label: 'Core', color: '#63b8e8' },
}

function PlayIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M8 5.2v13.6L19 12 8 5.2z" />
    </svg>
  )
}

function ArrowDownIcon() {
  return (
    <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M10 3.5v11.5M5.5 10.5L10 15l4.5-4.5" />
    </svg>
  )
}

function Chevron({ className }) {
  return (
    <svg
      className={className}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M6 9l6 6 6-6" />
    </svg>
  )
}

function ShotImage({ shot, eager = false, className = '' }) {
  const smW = shot.kind === 'mobile' ? '720w' : '1080w'
  const sizes =
    shot.kind === 'mobile'
      ? '(max-width: 640px) 58vw, 270px'
      : '(max-width: 980px) 94vw, 900px'
  return (
    <img
      className={className}
      src={shot.src}
      srcSet={`${shot.srcSm} ${smW}, ${shot.src} ${shot.width}w`}
      sizes={sizes}
      alt={shot.alt}
      width={shot.width}
      height={shot.height}
      loading={eager ? 'eager' : 'lazy'}
      decoding={eager ? 'sync' : 'async'}
    />
  )
}

function PhoneFrame({ shots, activeId, className = '', eager = false }) {
  return (
    <div className={`e7-phone ${className}`}>
      <div className="e7-phone-bezel">
        <div className="e7-phone-screen">
          {shots.map((shot) => {
            const on = activeId ? shot.id === activeId : true
            return (
              <ShotImage
                key={shot.id}
                shot={shot}
                eager={eager && on}
                className={shots.length > 1 ? `e7-swap-img ${on ? 'is-active' : ''}` : ''}
              />
            )
          })}
          <i className="e7-glare" aria-hidden="true" />
        </div>
      </div>
    </div>
  )
}

function LaptopFrame({ shots, activeId, className = '' }) {
  return (
    <div className={`e7-laptop ${className}`}>
      <div className="e7-laptop-lid">
        <div className="e7-laptop-screen">
          {shots.map((shot) => {
            const on = activeId ? shot.id === activeId : true
            return (
              <ShotImage
                key={shot.id}
                shot={shot}
                className={shots.length > 1 ? `e7-swap-img ${on ? 'is-active' : ''}` : ''}
              />
            )
          })}
          <i className="e7-glare" aria-hidden="true" />
        </div>
      </div>
      <i className="e7-laptop-base" aria-hidden="true" />
    </div>
  )
}

export default function Release703() {
  const rootRef = useRef(null)
  const railRef = useRef(null)
  const tabRefs = useRef({})
  const upgradeListRef = useRef(null)
  const upgradeRefs = useRef({})

  const [thumb, setThumb] = useState({ x: 0, w: 0, ready: false })
  const [upIndicator, setUpIndicator] = useState({ y: 0, h: 48, ready: false })
  const [scrolled, setScrolled] = useState(false)

  const [surface, setSurface] = useState(() => {
    try {
      return window.localStorage.getItem(SURFACE_KEY) === 'oled' ? 'oled' : 'obsidian'
    } catch {
      return 'obsidian'
    }
  })
  const [activeNav, setActiveNav] = useState(null)
  const [themeScreenIdx, setThemeScreenIdx] = useState(0)
  const [audioView, setAudioView] = useState('phone')
  const [deskModeIdx, setDeskModeIdx] = useState(0)
  const [upgradeIdx, setUpgradeIdx] = useState(0)
  const [syncSub, setSyncSub] = useState('chem')
  const [filmManifest, setFilmManifest] = useState({
    video: MEDIA_703.filmTargetSrc,
    poster: MEDIA_703.filmPoster,
  })
  const [filmPlaying, setFilmPlaying] = useState(false)
  const [filter, setFilter] = useState('all')
  const [query, setQuery] = useState('')
  const [openGroups, setOpenGroups] = useState(() =>
    Object.fromEntries(CHANGELOG_703.map((g) => [g.id, true])),
  )

  const categoryCounts = useMemo(() => {
    const counts = { all: 0, mobile: 0, desktop: 0, audio: 0, engine: 0 }
    for (const g of CHANGELOG_703) {
      for (const item of g.items) {
        counts.all += 1
        if (counts[item.cat] !== undefined) counts[item.cat] += 1
      }
    }
    return counts
  }, [])

  // Sliding dark-glass filter pill thumb (GPU transform only)
  useLayoutEffect(() => {
    const measure = () => {
      const btn = tabRefs.current[filter]
      const rail = railRef.current
      if (!btn || !rail) return
      setThumb({ x: btn.offsetLeft, w: btn.offsetWidth, ready: true })
    }
    measure()
    window.addEventListener('resize', measure)
    return () => window.removeEventListener('resize', measure)
  }, [filter])

  // Sliding indicator bar on Eight More Upgrades list (GPU transform only)
  useLayoutEffect(() => {
    const measure = () => {
      const btn = upgradeRefs.current[upgradeIdx]
      const list = upgradeListRef.current
      if (!btn || !list) return
      setUpIndicator({ y: btn.offsetTop, h: btn.offsetHeight, ready: true })
    }
    measure()
    window.addEventListener('resize', measure)
    return () => window.removeEventListener('resize', measure)
  }, [upgradeIdx])

  useEffect(() => {
    const prevBg = document.body.style.backgroundColor
    const prevColor = document.body.style.color
    const prevPad = document.documentElement.style.scrollPaddingTop
    document.body.style.backgroundColor = surface === 'oled' ? '#000000' : '#050706'
    document.body.style.color = '#f6f8f7'
    document.documentElement.style.scrollPaddingTop = '0px'
    try {
      window.localStorage.setItem(SURFACE_KEY, surface)
    } catch {
      /* ignore storage errors */
    }
    return () => {
      document.body.style.backgroundColor = prevBg
      document.body.style.color = prevColor
      document.documentElement.style.scrollPaddingTop = prevPad
    }
  }, [surface])

  useEffect(() => {
    let alive = true
    fetch(MEDIA_703.filmManifest)
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => {
        if (alive && d) {
          setFilmManifest({
            video: d.video || null,
            poster: d.poster || MEDIA_703.filmPoster,
          })
        }
      })
      .catch(() => {})
    return () => {
      alive = false
    }
  }, [])

  // Hero GPU parallax + subtle cursor sheen vars (zero React re-renders) + header compression
  useEffect(() => {
    const root = rootRef.current
    if (!root) return undefined

    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    let raf = 0

    const update = () => {
      raf = 0
      const sy = window.scrollY
      const hy = reduced ? 0 : Math.min(1, Math.max(0, sy / Math.max(1, window.innerHeight)))
      root.style.setProperty('--hy', hy.toFixed(4))
      setScrolled((prev) => (prev === sy > 48 ? prev : sy > 48))
    }

    const onScroll = () => {
      if (!raf) raf = requestAnimationFrame(update)
    }

    let pRaf = 0
    let targetMx = 0
    let targetMy = 0
    const applyPointer = () => {
      pRaf = 0
      root.style.setProperty('--mx', targetMx.toFixed(3))
      root.style.setProperty('--my', targetMy.toFixed(3))
    }
    const onPointerMove = (e) => {
      if (reduced || e.pointerType === 'touch') return
      targetMx = (e.clientX / Math.max(1, window.innerWidth) - 0.5) * 2
      targetMy = (e.clientY / Math.max(1, window.innerHeight) - 0.5) * 2
      if (!pRaf) pRaf = requestAnimationFrame(applyPointer)
    }

    update()
    window.addEventListener('scroll', onScroll, { passive: true })
    window.addEventListener('resize', onScroll)
    window.addEventListener('pointermove', onPointerMove, { passive: true })
    return () => {
      window.removeEventListener('scroll', onScroll)
      window.removeEventListener('resize', onScroll)
      window.removeEventListener('pointermove', onPointerMove)
      if (raf) cancelAnimationFrame(raf)
      if (pRaf) cancelAnimationFrame(pRaf)
    }
  }, [])

  // IntersectionObserver live scroll-spy for floating top pill
  useEffect(() => {
    if (!('IntersectionObserver' in window)) return undefined
    const visible = new Map()
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) visible.set(entry.target.id, entry.intersectionRatio)
          else visible.delete(entry.target.id)
        }
        if (visible.size === 0) {
          if (window.scrollY < window.innerHeight * 0.5) setActiveNav(null)
          return
        }
        let bestId = null
        let bestRatio = -1
        for (const [id, ratio] of visible.entries()) {
          if (ratio > bestRatio) {
            bestRatio = ratio
            bestId = id
          }
        }
        const mapped = bestId === 'cinema' ? 'desktop' : bestId === 'get' ? null : bestId
        setActiveNav(mapped)
      },
      { rootMargin: '-18% 0px -42% 0px', threshold: [0.05, 0.25, 0.5, 0.75] },
    )

    for (const id of SPY_IDS) {
      const el = document.getElementById(id)
      if (el) observer.observe(el)
    }
    return () => observer.disconnect()
  }, [])

  // Staggered GPU-only IntersectionObserver scroll reveals
  useEffect(() => {
    const root = rootRef.current
    if (!root) return undefined
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const reveals = root.querySelectorAll('.e7-reveal')
    if (reduced || !('IntersectionObserver' in window)) {
      reveals.forEach((el) => el.classList.add('is-in'))
      return undefined
    }
    const io = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-in')
            io.unobserve(entry.target)
          }
        }
      },
      { threshold: 0.1 },
    )
    reveals.forEach((el) => io.observe(el))
    return () => io.disconnect()
  }, [])

  const activeThemeScreen = THEME_PREVIEW_SCREENS[themeScreenIdx] ?? THEME_PREVIEW_SCREENS[0]
  const activeDeskMode = DESKTOP_MODES_703[deskModeIdx] ?? DESKTOP_MODES_703[0]
  const activeUpgrade = EIGHT_UPGRADES_703[upgradeIdx] ?? EIGHT_UPGRADES_703[0]

  const activeUpgradeShot = useMemo(() => {
    if (activeUpgrade.alternates) {
      return activeUpgrade.alternates.find((a) => a.id === syncSub)?.shot ?? activeUpgrade.shot
    }
    return activeUpgrade.shot
  }, [activeUpgrade, syncSub])

  const filteredChangelog = useMemo(() => {
    const q = query.trim().toLowerCase()
    return CHANGELOG_703.map((group) => {
      const items = group.items.filter((item) => {
        const matchCat = filter === 'all' || item.cat === filter
        const matchQ =
          !q ||
          `${item.tag} ${item.title} ${item.body} ${group.group}`.toLowerCase().includes(q)
        return matchCat && matchQ
      })
      return { ...group, items }
    }).filter((group) => group.items.length > 0)
  }, [filter, query])

  const totalMatches = filteredChangelog.reduce((sum, g) => sum + g.items.length, 0)

  return (
    <div className="e7" data-surface={surface} ref={rootRef}>
      {/* Floating Liquid Glass Nav Pill — live scroll-spy & scroll compression */}
      <header className={`e7-head ${scrolled ? 'is-scrolled' : ''}`}>
        <a className="e7-brand" href="#top" aria-label={`Exhale ${VERSION_703}`}>
          <img src={MEDIA_703.logo} alt="" width="26" height="26" />
          <span>Exhale</span>
          <b className="e7-badge">{VERSION_703}</b>
        </a>

        <nav className="e7-nav" aria-label="On this page">
          {NAV_LINKS.map((link) => (
            <a
              key={link.id}
              href={`#${link.id}`}
              aria-current={activeNav === link.id ? 'true' : undefined}
            >
              {link.label}
            </a>
          ))}
        </nav>

        <div className="e7-head-right">
          <a className="e7-btn e7-btn-nav" href="#get">
            Download
          </a>
        </div>
      </header>

      <main id="top">
        {/* 1. Pure Monumental Hero — ZERO buttons, feathered melt into canvas */}
        <section className="e7-hero">
          <div className="e7-hero-bg" aria-hidden="true">
            <img
              src={MEDIA_703.heroBg}
              srcSet={`${MEDIA_703.heroBgSm} 1280w, ${MEDIA_703.heroBg} 1920w`}
              sizes="100vw"
              alt=""
              width="1920"
              height="1080"
              fetchPriority="high"
            />
          </div>
          <div className="e7-hero-scrim" aria-hidden="true" />

          <div className="e7-hero-lockup">
            <div className="hero-703-stack" aria-hidden="true">
              <span className="hero-703-numeral-back">{CODE_703}</span>
              <p className="hero-703-numeral" data-text={CODE_703}>
                {CODE_703}
              </p>
            </div>
            <h1 className="hero-703-wordmark">Exhale</h1>
            <p className="e7-hero-line">
              What&rsquo;s new in <span className="e7-hero-ver">{VERSION_703}</span>
            </p>
          </div>

          <div className="e7-scroll-pill" aria-hidden="true">
            <i />
          </div>
        </section>

        {/* 2. Launch Film 16:9 Theater */}
        <section className="e7-band e7-band-film" id="film">
          <div className="e7-band-aura e7-aura-film" aria-hidden="true" />

          <div className="e7-band-inner">
            <div className="e7-center-head e7-reveal">
              <h2 className="e7-h2">Watch 703.</h2>
              <p className="e7-sub e7-sub-center">
                The official release film, framed for full 1440p60 playback.
              </p>
            </div>

            <div className="e7-film-box e7-reveal e7-d1">
              {filmManifest.video && filmPlaying ? (
                <video
                  src={filmManifest.video}
                  poster={filmManifest.poster}
                  controls
                  autoPlay
                  playsInline
                  preload="metadata"
                  aria-label={`Exhale ${VERSION_703} launch film`}
                />
              ) : (
                <>
                  <img
                    src={filmManifest.poster}
                    alt={`Exhale ${CODE_703} launch film preview`}
                    width="1920"
                    height="1080"
                    loading="lazy"
                    decoding="async"
                  />
                  <div className="e7-film-overlay">
                    <button
                      type="button"
                      className="e7-play-orb"
                      onClick={() => setFilmPlaying(true)}
                      aria-label="Play launch film"
                    >
                      <PlayIcon />
                    </button>
                    <p className="e7-film-label">Exhale {CODE_703} Launch Film</p>
                    <p className="e7-film-meta">49 s &middot; 1440p60</p>
                  </div>
                </>
              )}
            </div>
          </div>
        </section>

        {/* 3. Theme Showcase — Emerald & Candlelit Gold */}
        <section className="e7-band" id="theme">
          <div className="e7-band-aura e7-aura-theme" aria-hidden="true" />

          <div className="e7-band-inner e7-theme-grid">
            <div className="e7-theme-copy e7-reveal">
              <h2 className="e7-h2">
                One tap.
                <br />
                <span className="e7-h2-emerald">A new world.</span>
              </h2>
              <p className="e7-sub">
                Candlelit gold and a green cloak sit behind every screen, with crisp emerald
                reserved for what is active.
              </p>

              <div className="e7-theme-controls">
                <div className="e7-mood-switch" role="group" aria-label="Surface preview">
                  <button
                    type="button"
                    aria-pressed={surface === 'obsidian'}
                    onClick={() => setSurface('obsidian')}
                  >
                    Obsidian &amp; Emerald
                  </button>
                  <button
                    type="button"
                    aria-pressed={surface === 'oled'}
                    onClick={() => setSurface('oled')}
                  >
                    Pure Black OLED
                  </button>
                </div>

                <div className="e7-pill-row" role="tablist" aria-label="Mobile screens">
                  {THEME_PREVIEW_SCREENS.map((item, idx) => (
                    <button
                      key={item.id}
                      type="button"
                      role="tab"
                      className="e7-pill"
                      aria-selected={idx === themeScreenIdx}
                      onClick={() => setThemeScreenIdx(idx)}
                    >
                      {item.label}
                    </button>
                  ))}
                </div>

                <p className="e7-caption-line">{activeThemeScreen.shot.caption}</p>
              </div>
            </div>

            <div className="e7-theme-stage e7-reveal e7-d1">
              <i className="e7-rim-halo e7-halo-theme" aria-hidden="true" />
              <PhoneFrame
                className="e7-theme-phone-main"
                shots={[SHOTS_703.phoneSetup]}
                eager
              />
              <PhoneFrame
                className="e7-theme-phone-alt"
                shots={THEME_PREVIEW_SCREENS.map((s) => s.shot)}
                activeId={activeThemeScreen.shot.id}
              />
            </div>
          </div>
        </section>

        {/* 4. Bit-Perfect Output — Warm Molten Gold Audio */}
        <section className="e7-band e7-band-audio" id="audio">
          <div className="e7-band-aura e7-aura-audio" aria-hidden="true">
            <img
              className="e7-band-aura-img"
              src={MEDIA_703.ribbonsBg}
              alt=""
              width="1920"
              height="1080"
              loading="lazy"
              decoding="async"
            />
            <i className="e7-audio-scrim" aria-hidden="true" />
          </div>

          <div className="e7-band-inner">
            <div className="e7-audio-head e7-reveal">
              <h2 className="e7-h2">
                <span className="e7-h2-gold">Bit-perfect output.</span>
              </h2>
              <p className="e7-sub e7-sub-center">Every bit. Untouched.</p>

              <div className="e7-audio-switch" role="tablist" aria-label="Sound output view">
                <button
                  type="button"
                  role="tab"
                  aria-selected={audioView === 'phone'}
                  onClick={() => setAudioView('phone')}
                >
                  Phone output
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={audioView === 'desktop'}
                  onClick={() => setAudioView('desktop')}
                >
                  Desktop output
                </button>
              </div>
            </div>

            <div className="e7-audio-grid">
              <div className="e7-audio-stage e7-reveal e7-d1">
                <i className="e7-rim-halo e7-halo-audio" aria-hidden="true" />
                {audioView === 'phone' ? (
                  <div className="e7-audio-phone-wrap e7-stage-in" key="phone">
                    <PhoneFrame shots={[SHOTS_703.phoneOutput]} />
                  </div>
                ) : (
                  <div className="e7-audio-desk-wrap e7-stage-in" key="desktop">
                    <LaptopFrame shots={[SHOTS_703.deskOutput]} />
                  </div>
                )}
              </div>

              <div className="e7-hairline-list e7-reveal e7-d2">
                {AUDIO_POINTS_703.map((pt) => (
                  <div className="e7-hairline-row" key={pt.title}>
                    <h3>{pt.title}</h3>
                    <p>{pt.body}</p>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </section>

        {/* 5A. Reborn Desktop Player — Rich Crimson-Amber Aura */}
        <section className="e7-band e7-band-tight" id="desktop">
          <div className="e7-band-aura e7-aura-desktop" aria-hidden="true" />

          <div className="e7-band-inner">
            <div className="e7-center-head e7-reveal">
              <h2 className="e7-h2">
                The desktop player, <span className="e7-h2-amber">reborn.</span>
              </h2>
              <p className="e7-sub e7-sub-center">
                Full-bleed artwork, split-view lyrics, and progress tinted to what is playing.
              </p>

              <div className="e7-center-tabs" role="tablist" aria-label="Desktop player views">
                {DESKTOP_MODES_703.map((m, idx) => (
                  <button
                    key={m.id}
                    type="button"
                    role="tab"
                    className="e7-pill"
                    aria-selected={idx === deskModeIdx}
                    onClick={() => setDeskModeIdx(idx)}
                  >
                    {m.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="e7-desktop-stage e7-reveal e7-d1">
              <i className="e7-rim-halo e7-halo-desktop" aria-hidden="true" />
              <div className="e7-desktop-frame">
                <LaptopFrame
                  shots={DESKTOP_MODES_703.map((m) => m.shot)}
                  activeId={activeDeskMode.shot.id}
                />
              </div>
            </div>

            <p className="e7-stage-caption e7-reveal e7-d2">{activeDeskMode.shot.caption}</p>
          </div>
        </section>

        {/* 5B. Video, Front Row — Twilight Blue → Sunset Aura */}
        <section className="e7-band e7-band-tight" id="cinema">
          <div className="e7-band-aura e7-aura-cinema" aria-hidden="true" />

          <div className="e7-band-inner">
            <div className="e7-center-head e7-reveal">
              <h2 className="e7-h2">
                Video, <span className="e7-h2-sky">front row.</span>
              </h2>
              <p className="e7-sub e7-sub-center">
                Detached cinema window with floating controls, live captions, and colour glow.
              </p>
            </div>

            <div className="e7-cinema-wrap e7-reveal e7-d1">
              <i className="e7-rim-halo e7-halo-cinema" aria-hidden="true" />
              <div className="e7-cinema-shell">
                <div className="e7-cinema-aspect">
                  <ShotImage shot={SHOTS_703.deskVideo} />
                  <i className="e7-glare" aria-hidden="true" />
                </div>
              </div>
            </div>

            <div className="e7-cinema-meta e7-reveal e7-d2">
              <span>
                <i aria-hidden="true" />
                Floating always-on-top window
              </span>
              <span>
                <i aria-hidden="true" />
                Live synced captions
              </span>
              <span>
                <i aria-hidden="true" />
                Pinch to fill or fit on mobile
              </span>
            </div>
          </div>
        </section>

        {/* 6. Immersive Lyrics — Deep Void Kinetic Stage */}
        <section className="e7-band e7-band-tight" id="lyrics">
          <div className="e7-band-aura e7-aura-lyrics" aria-hidden="true" />

          <div className="e7-band-inner">
            <div className="e7-center-head e7-reveal">
              <h2 className="e7-h2">Immersive Lyrics.</h2>
              <p className="e7-sub e7-sub-center">
                Every word in motion, lit by reactive edge beams and a subtle clock.
              </p>
            </div>

            <div className="e7-lyrics-stage e7-reveal e7-d1">
              <i className="e7-rim-halo e7-halo-lyrics" aria-hidden="true" />
              <i className="e7-lyrics-beam e7-lyrics-beam-l" aria-hidden="true" />
              <i className="e7-lyrics-beam e7-lyrics-beam-r" aria-hidden="true" />

              <div className="e7-lyrics-wall">
                <div className="e7-lyrics-wall-inner">
                  <ShotImage shot={SHOTS_703.deskLyrics} />
                  <i className="e7-glare" aria-hidden="true" />
                </div>
              </div>

              <div className="e7-lyrics-phone-float">
                <PhoneFrame shots={[SHOTS_703.phoneLyrics]} />
              </div>
            </div>
          </div>
        </section>

        {/* 7. Eight More Upgrades — Sliding Indicator Switcher + Measured Strip */}
        <section className="e7-band" id="upgrades">
          <div className="e7-band-aura e7-aura-upgrades" aria-hidden="true" />

          <div className="e7-band-inner">
            <div className="e7-center-head e7-reveal">
              <h2 className="e7-h2">Eight more upgrades.</h2>
              <p className="e7-sub e7-sub-center">
                Every detail across search, mixing, shortcuts, sync, and speed.
              </p>
            </div>

            <div className="e7-orbit-layout">
              <div
                className="e7-orbit-list e7-reveal"
                role="tablist"
                aria-label="Eight upgrades"
                ref={upgradeListRef}
              >
                {upIndicator.ready ? (
                  <i
                    className="e7-orbit-rail-thumb"
                    aria-hidden="true"
                    style={{
                      height: `${upIndicator.h}px`,
                      transform: `translate3d(0, ${upIndicator.y}px, 0)`,
                      '--up-accent': activeUpgrade.accent,
                    }}
                  />
                ) : null}
                {EIGHT_UPGRADES_703.map((item, idx) => (
                  <button
                    key={item.id}
                    type="button"
                    role="tab"
                    ref={(el) => {
                      upgradeRefs.current[idx] = el
                    }}
                    className="e7-orbit-item"
                    aria-selected={idx === upgradeIdx}
                    onClick={() => setUpgradeIdx(idx)}
                    onMouseEnter={() => setUpgradeIdx(idx)}
                  >
                    <span>{item.label}</span>
                    <i
                      className="e7-orbit-dot"
                      style={{ backgroundColor: item.accent }}
                      aria-hidden="true"
                    />
                  </button>
                ))}
              </div>

              <div className="e7-orbit-panel e7-reveal e7-d1">
                <div className="e7-orbit-visual" style={{ '--up-accent': activeUpgrade.accent }}>
                  <i className="e7-rim-halo e7-halo-upgrade" aria-hidden="true" />
                  <div className="e7-stage-in" key={activeUpgradeShot.id}>
                    {activeUpgradeShot.kind === 'mobile' ? (
                      <div className="e7-orbit-phone">
                        <PhoneFrame shots={[activeUpgradeShot]} />
                      </div>
                    ) : (
                      <div className="e7-orbit-desk">
                        <LaptopFrame shots={[activeUpgradeShot]} />
                      </div>
                    )}
                  </div>
                </div>

                {activeUpgrade.alternates ? (
                  <div className="e7-pill-row" role="tablist" aria-label="Sync and settings views">
                    {activeUpgrade.alternates.map((alt) => (
                      <button
                        key={alt.id}
                        type="button"
                        role="tab"
                        className="e7-pill"
                        aria-selected={syncSub === alt.id}
                        onClick={() => setSyncSub(alt.id)}
                      >
                        {alt.label}
                      </button>
                    ))}
                  </div>
                ) : null}

                <div className="e7-orbit-copy e7-stage-in" key={activeUpgrade.id}>
                  <span className="e7-orbit-tag">{activeUpgrade.tag}</span>
                  <h3>{activeUpgrade.headline}</h3>
                  <p>{activeUpgrade.body}</p>
                </div>
              </div>
            </div>

            <div className="e7-metrics e7-reveal e7-d2">
              {MEASURED_NUMBERS_703.map((m) => (
                <div className="e7-metric-cell" key={m.label}>
                  <b className="e7-metric-val">{m.metric}</b>
                  <span className="e7-metric-before">{m.before}</span>
                  <span className="e7-metric-lbl">{m.label}</span>
                </div>
              ))}
            </div>
            <p className="e7-metric-note">Measured on one test PC during the 703 release audit.</p>
          </div>
        </section>

        {/* 8. Flagship Download Finale (Strictly BEFORE Changelog) */}
        <section className="e7-get" id="get">
          <div className="e7-get-bg" aria-hidden="true">
            <img
              src={MEDIA_703.emblemBg}
              alt=""
              width="1920"
              height="1080"
              loading="lazy"
              decoding="async"
            />
          </div>
          <div className="e7-get-scrim" aria-hidden="true" />

          <div className="e7-get-inner e7-reveal">
            <div className="e7-get-emblem-wrap">
              <i className="e7-get-emblem-halo" aria-hidden="true" />
              <img
                className="e7-get-icon"
                src={MEDIA_703.logoLg}
                alt={`Exhale ${CODE_703}`}
                width="88"
                height="88"
              />
            </div>

            <h2 className="e7-h2 e7-get-title">Exhale {VERSION_703}.</h2>
            <p className="e7-sub e7-sub-center">
              Open source, free forever, and built without tracking.
            </p>

            <div className="e7-dl-grid">
              <a
                className="e7-dl-card e7-dl-card-primary"
                href={RELEASE_ASSETS_703.android.href}
                target="_blank"
                rel="noreferrer"
              >
                <div className="e7-dl-copy">
                  <strong>Android</strong>
                  <span>Universal APK &middot; Android 8.0+</span>
                </div>
                <span className="e7-dl-act">
                  Get APK
                  <ArrowDownIcon />
                </span>
              </a>

              <a
                className="e7-dl-card"
                href={RELEASE_ASSETS_703.windows.href}
                target="_blank"
                rel="noreferrer"
              >
                <div className="e7-dl-copy">
                  <strong>Windows</strong>
                  <span>64-bit Installer &middot; v{VERSION_703}</span>
                </div>
                <span className="e7-dl-act">
                  Get Setup
                  <ArrowDownIcon />
                </span>
              </a>
            </div>

            <div className="e7-facts">
              <span>GPL-3.0 open source</span>
              <span>Zero tracking</span>
              <span>In-app updates</span>
            </div>

            <nav className="e7-earlier" aria-label="Release archive">
              <a href={RELEASE_TAG_703_URL} target="_blank" rel="noreferrer">
                v{VERSION_703}
              </a>
              {ALL_RELEASES.map((rel) => (
                <Link key={rel.version} to={releasePath(rel)}>
                  {rel.version}
                </Link>
              ))}
            </nav>
          </div>
        </section>

        {/* 9. Architectural Obsidian Release Ledger — Strictly AT THE VERY END */}
        <section className="e7-band e7-band-changelog" id="changelog">
          <div className="e7-divider-glow" aria-hidden="true" />
          <div className="e7-band-aura e7-aura-changelog" aria-hidden="true" />

          <div className="e7-band-inner">
            <div className="e7-log-hero e7-reveal">
              <h2 className="e7-h2 e7-log-title">
                Everything since <span className="e7-log-accent">601.</span>
              </h2>
              <div className="e7-log-pill-row">
                <span className="e7-log-counter">
                  <i className="e7-log-counter-dot" aria-hidden="true" />
                  <span>
                    <b>{totalMatches}</b> verified changes across mobile, desktop, audio, and core
                  </span>
                </span>
              </div>
            </div>

            <div className="e7-log-wrap e7-reveal e7-d1">
              <div className="e7-log-toolbar">
                <div
                  className="e7-log-rail"
                  role="tablist"
                  aria-label="Filter changelog"
                  ref={railRef}
                >
                  {thumb.ready ? (
                    <i
                      className="e7-log-thumb"
                      aria-hidden="true"
                      style={{
                        width: `${thumb.w}px`,
                        transform: `translate3d(${thumb.x}px, 0, 0)`,
                      }}
                    />
                  ) : null}
                  {LOG_FILTERS.map((f) => (
                    <button
                      key={f.id}
                      type="button"
                      role="tab"
                      ref={(el) => {
                        tabRefs.current[f.id] = el
                      }}
                      aria-selected={filter === f.id}
                      onClick={() => setFilter(f.id)}
                    >
                      <span>{f.label}</span>
                      <em className="e7-log-tab-n">{categoryCounts[f.id]}</em>
                    </button>
                  ))}
                </div>

                <input
                  type="search"
                  className="e7-log-search"
                  placeholder="Search ledger"
                  aria-label="Search changelog entries"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                />
              </div>

              <div className="e7-ledger e7-stage-in" key={`${filter}-${query.trim().length > 0}`}>
                {filteredChangelog.map((group) => {
                  const isOpen =
                    Boolean(openGroups[group.id]) ||
                    query.trim().length > 0 ||
                    filter !== 'all'
                  return (
                    <article className="e7-ledger-group" data-open={isOpen} key={group.id}>
                      <button
                        type="button"
                        className="e7-ledger-trigger"
                        aria-expanded={isOpen}
                        onClick={() => setOpenGroups((p) => ({ ...p, [group.id]: !isOpen }))}
                      >
                        <div className="e7-ledger-head">
                          <h3>{group.group}</h3>
                          <p>{group.summary}</p>
                        </div>
                        <span className="e7-ledger-meta">
                          <span className="e7-ledger-count">{group.items.length}</span>
                          <Chevron className="e7-log-chev" />
                        </span>
                      </button>

                      {isOpen ? (
                        <ul className="e7-ledger-rows">
                          {group.items.map((item) => {
                            const cm = CAT_META[item.cat] ?? CAT_META.engine
                            return (
                              <li className="e7-ledger-row" key={item.title}>
                                <div className="e7-ledger-tags">
                                  <span
                                    className="e7-cat-dot"
                                    style={{ backgroundColor: cm.color }}
                                    aria-hidden="true"
                                  />
                                  <span className="e7-tag" data-t={item.tag}>
                                    {item.tag[0] + item.tag.slice(1).toLowerCase()}
                                  </span>
                                </div>
                                <div className="e7-ledger-body">
                                  <strong>{item.title}</strong>
                                  <span>{item.body}</span>
                                </div>
                                <span className="e7-ledger-cat">{cm.label}</span>
                              </li>
                            )
                          })}
                        </ul>
                      ) : null}
                    </article>
                  )
                })}
              </div>
            </div>
          </div>
        </section>
      </main>

      <footer className="e7-footer">
        <div className="e7-footer-in">
          <span>&copy; {new Date().getFullYear()} Exhale &middot; GPL-3.0</span>
          <div>
            <Link to="/">Homepage</Link>
            <Link to="/support">Support</Link>
            <a href={REPO_URL} target="_blank" rel="noreferrer">
              Source
            </a>
            <a href={RELEASES_URL} target="_blank" rel="noreferrer">
              Releases
            </a>
          </div>
        </div>
      </footer>
    </div>
  )
}
