import { useEffect, useRef } from 'react'
import { SiteFooter } from '../components/Chrome.jsx'
import { Link } from '../router.jsx'
import { ALL_RELEASES, releasePath } from '../releases.js'
import { REPO } from '../content.js'
import { useScrollVars } from './Release506.jsx'
import '../components/keyhero.css'
import '../release506.css'
import '../release601.css'

/*
 * Exhale 1.0.601, laid out as a ColorOS 17 launch page: centred statements over the release's key
 * art, real hardware on glass stages, and pinned scroll sequences where the stage stays and what is
 * on it changes. Every screen is a real 1.0.601 capture. Content lives in release601.js.
 */

const asset = (release, name) => `${REPO}/releases/download/v${release.version}/${name}`
export const apk601 = (release) => asset(release, `Exhale-${release.version}.apk`)
export const setup601 = (release) => asset(release, `Exhale-Setup-${release.version}.exe`)

const reduced = () => typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

/**
 * Every [data-pin] section gets --p (0..1, how far through its pinned stretch) and, when it has
 * data-steps, data-step (which step is showing). Styles only; React never re-renders on scroll.
 */
export function usePins(root) {
  useEffect(() => {
    const node = root.current
    if (!node) return undefined
    const pins = [...node.querySelectorAll('[data-pin]')].filter((pin) => !pin.closest('.a6'))
    let frame = 0
    const apply = () => {
      frame = 0
      const vh = window.innerHeight
      for (const pin of pins) {
        const box = pin.getBoundingClientRect()
        const p = reduced() ? 1 : Math.min(1, Math.max(0, -box.top / Math.max(1, box.height - vh)))
        pin.style.setProperty('--p', p.toFixed(4))
        const steps = Number(pin.dataset.steps || 0)
        if (steps) pin.dataset.step = String(Math.min(steps - 1, Math.floor(p * steps * 0.999)))
      }
    }
    const onScroll = () => { if (!frame) frame = requestAnimationFrame(apply) }
    apply()
    window.addEventListener('scroll', onScroll, { passive: true })
    window.addEventListener('resize', onScroll)
    return () => {
      window.removeEventListener('scroll', onScroll)
      window.removeEventListener('resize', onScroll)
      if (frame) cancelAnimationFrame(frame)
    }
  }, [root])
}

/* ------------------------------------------------------------- hardware */

/** A phone: titanium rim, thin black bezel, the capture as its screen, glass glare over it. */
export function Phone({ src, alt, className = '', eager = false, screens }) {
  return (
    <div className={`dv-phone ${className}`}>
      <div className="dv-screen">
        {screens
          ? screens.map((s, i) => <img key={s.src} src={s.src} alt={s.alt} data-i={i} loading={eager ? 'eager' : 'lazy'} decoding="async" />)
          : <img src={src} alt={alt} loading={eager ? 'eager' : 'lazy'} decoding="async" />}
      </div>
      <i className="dv-glare" aria-hidden="true" />
    </div>
  )
}

/** A round watch: brushed case, crown and button, a strap above and below. */
export function Watch({ src, alt, className = '', eager = false, screens }) {
  return (
    <div className={`dv-watch ${className}`}>
      <i className="dv-strap dv-strap-top" aria-hidden="true" />
      <i className="dv-strap dv-strap-bottom" aria-hidden="true" />
      <i className="dv-crown" aria-hidden="true" />
      <div className="dv-case">
        <div className="dv-face">
          {screens
            ? screens.map((s, i) => <img key={s.src} src={s.src} alt={s.alt} data-i={i} loading={eager ? 'eager' : 'lazy'} decoding="async" />)
            : <img src={src} alt={alt} loading={eager ? 'eager' : 'lazy'} decoding="async" />}
        </div>
      </div>
    </div>
  )
}

/** A laptop: the lid with the capture on it, and the aluminium base. */
export function Pc({ src, alt, className = '', eager = false }) {
  return (
    <div className={`dv-laptop ${className}`}>
      <div className="dv-lid">
        <div className="dv-display"><img src={src} alt={alt} loading={eager ? 'eager' : 'lazy'} decoding="async" /></div>
        <i className="dv-glare" aria-hidden="true" />
      </div>
      <i className="dv-base" aria-hidden="true" />
    </div>
  )
}

/** The three together on one stage: the laptop behind, the phone and the watch in front. */
export function Trio({ shots, eager = true }) {
  return (
    <div className="r6-trio">
      <Pc {...shots.pc} className="r6-trio-pc" eager={eager} />
      <Phone {...shots.phone} className="r6-trio-phone" eager={eager} />
      <Watch {...shots.watch} className="r6-trio-watch" eager={eager} />
      <i className="r6-floor" aria-hidden="true" />
    </div>
  )
}

/* ------------------------------------------------------------- sections */

function Header({ release }) {
  return (
    <header className="r6-head">
      <Link className="r6-brand" to="/" aria-label="Exhale, home">
        <img src="/logo-601.png" alt="" width="26" height="26" />
        <span>Exhale</span>
        <b>{release.version}</b>
      </Link>
      <nav className="r6-nav" aria-label="On this page">
        {release.chapters.filter((c) => c.id !== 'get').map((c) => <a key={c.id} href={`#${c.id}`}>{c.label}</a>)}
      </nav>
      <a className="r6-btn r6-btn-sm" href="#get">Download</a>
    </header>
  )
}

/**
 * The opening, as 1.0.506's page opens: the release number large over the key art, dissolving as
 * the page scrolls, then the line, the dek and the buttons landing. 506's own rules (release506.css,
 * driven by useScrollVars), relit in the 601 palette by `.a6-vi`. As the number dissolves the
 * laptop rises into the stage, the phone and the watch sweep in from either side, and the lockup
 * lands beneath them.
 */
function Opening({ release }) {
  return (
    <div className="a6 a6-vi">
      <section className="a6-hero a6-hero-601" data-pin>
        <div className="a6-hero-stage">
          <div className="a6-hero-bg" aria-hidden="true" style={{ backgroundImage: `url('${release.heroImage}')` }} />
          <div className="a6-hero-vignette" aria-hidden="true" />

          <div className="a6-hero-kv">
            <p className="kh-plain-num a6-hero-num">{release.code}</p>
            <h1 className="kh-plain-name">Exhale</h1>
            <p className="kh-plain-line">What’s new in {release.version}</p>
          </div>

          <div className="a6-hero-trio" aria-hidden="true">
            <Trio shots={release.page.trio} />
          </div>

          <div className="a6-hero-lockup">
            <p className="a6-eyebrow">{release.eyebrow} · {release.date}</p>
            <h2 className="a6-hero-title">
              <span>{release.tagline[0]}</span> <span className="a6-gold">{release.tagline[1]}</span>
            </h2>
            <p className="a6-hero-dek">{release.dek}</p>
            <div className="a6-hero-actions">
              <a className="kh-pill kh-pill-primary" href={apk601(release)}>Download for Android</a>
              <a className="kh-pill kh-pill-secondary" href={setup601(release)}>Download for Windows</a>
            </div>
          </div>

          <div className="a6-scroll-cue" aria-hidden="true"><span /></div>
        </div>
      </section>
    </div>
  )
}

function Film601() {
  return (
    <section className="r6-sec r6-film" id="film">
      <header className="r6-sec-head">
        <p className="r6-kicker">Launch film</p>
        <h2 className="r6-h2">The 1.0.601 film.</h2>
        <p className="r6-lede">The original release film for Exhale 1.0.601, archived right beside the release it introduced.</p>
      </header>
      <div className="r6-film-frame">
        <video
          src="/media/film-601.mp4"
          poster="/media/film-601-poster.jpg"
          controls
          playsInline
          preload="metadata"
          aria-label="The original Exhale 1.0.601 launch film."
        />
      </div>
    </section>
  )
}

export function Connect({ data }) {
  const shots = Object.fromEntries(data.stations.map((s) => [s.kind, s]))
  return (
    <section className="r6-pinned r6-connect" id="connect" data-pin data-steps={data.stations.length}>
      <div className="r6-sticky">
        <div className="r6-glow" aria-hidden="true" />
        <header className="r6-pin-head">
          <h2 className="r6-h2">{data.line}</h2>
          <div className="r6-captions">
            {data.stations.map((s, i) => (
              <div className="r6-caption" data-i={i} key={s.stop}>
                <h3>{s.title}</h3>
                <p>{s.body}</p>
              </div>
            ))}
          </div>
        </header>
        <div className="r6-connect-stage">
          <Pc {...shots.pc} className="cx-pc" />
          <Phone {...shots.phone} className="cx-phone" />
          <Watch {...shots.watch} className="cx-watch" />
          <i className="r6-floor" aria-hidden="true" />
        </div>
        <ol className="r6-dots" aria-label="Steps">
          {data.stations.map((s, i) => <li key={s.stop} data-i={i}>{s.stop}</li>)}
        </ol>
      </div>
    </section>
  )
}

export function WatchSequence({ data }) {
  return (
    <section className="r6-pinned r6-watchseq" id="watch" data-pin data-steps={data.faces.length}>
      <div className="r6-sticky">
        <div className="r6-art r6-art-soft" aria-hidden="true" />
        <header className="r6-pin-head">
          <p className="r6-kicker">Exhale for Wear OS</p>
          <h2 className="r6-h2">On your wrist.</h2>
        </header>
        <Watch className="ws-watch" screens={data.faces} />
        <div className="r6-captions r6-captions-low">
          {data.faces.map((f, i) => (
            <div className="r6-caption" data-i={i} key={f.caption}>
              <h3>{f.caption}</h3>
              <p>{f.body}</p>
            </div>
          ))}
        </div>
        <ol className="r6-dots" aria-label="Screens">
          {data.faces.map((f, i) => <li key={f.caption} data-i={i}>{f.caption}</li>)}
        </ol>
      </div>
    </section>
  )
}

function Bento({ player, sound }) {
  const [a, b, c, d] = player.points
  return (
    <section className="r6-sec" id="player">
      <header className="r6-sec-head">
        <h2 className="r6-h2">{player.line}</h2>
        <p className="r6-lede">The player, the lyrics and the sound, all rebuilt for 1.0.601.</p>
      </header>
      <div className="r6-bento">
        <article className="bn bn-tall bn-a">
          <h3>{a.t}</h3><p>{a.b}</p>
          <Phone {...player.shots[0]} className="bn-phone" />
        </article>
        <article className="bn bn-tall bn-b">
          <h3>{b.t}</h3><p>{b.b}</p>
          <Phone {...player.shots[1]} className="bn-phone" />
        </article>
        {sound.tiles.map((t, i) => (
          <article className={`bn bn-stat bn-s${i}`} key={t.stat} id={i === 0 ? 'sound' : undefined}>
            <b className="bn-figure">{t.stat}</b>
            <h3>{t.t}</h3><p>{t.b}</p>
          </article>
        ))}
        <article className="bn bn-wide bn-c"><h3>{c.t}</h3><p>{c.b}</p></article>
        <article className="bn bn-wide bn-d"><h3>{d.t}</h3><p>{d.b}</p></article>
        {sound.lyrics.map((l, i) => (
          <article className={`bn bn-wide bn-l${i}`} key={l.t}><h3>{l.t}</h3><p>{l.b}</p></article>
        ))}
      </div>
    </section>
  )
}

/**
 * Updating, as a before and after: one phone holds 1.0.506's About card and becomes 1.0.601's as
 * you scroll, the gold light behind it giving way to the new art, while everything that comes
 * across ticks off beside it.
 */
function Update({ data }) {
  const n = data.carried.length
  return (
    <section className="r6-pinned r6-upgrade" id="update" data-pin>
      <div className="r6-sticky">
        <div className="ug-bg ug-bg-old" aria-hidden="true" />
        <div className="ug-bg ug-bg-new" aria-hidden="true" />
        <header className="r6-pin-head">
          <h2 className="r6-h2">{data.line[0]}<br /><span className="ug-second">{data.line[1]}</span></h2>
        </header>
        <div className="ug-grid">
          <div className="ug-copy">
            {data.points.map((pt) => (
              <div key={pt.t}><h3>{pt.t}</h3><p>{pt.b}</p></div>
            ))}
          </div>
          <div className="ug-device">
            <Phone screens={[data.before, data.after]} className="ug-phone" />
            <p className="ug-version" aria-hidden="true">
              <span className="ug-v-old">{data.before.version}</span>
              <span className="ug-v-new">{data.after.version}</span>
            </p>
          </div>
          <ul className="ug-list" aria-label="What comes across">
            {data.carried.map((item, i) => (
              <li key={item} style={{ '--t': (0.12 + (i / n) * 0.62).toFixed(3) }}>
                <i aria-hidden="true" />{item}
              </li>
            ))}
          </ul>
        </div>
      </div>
    </section>
  )
}

function GetIt({ release }) {
  return (
    <section className="r6-get" id="get">
      <div className="r6-art" aria-hidden="true" style={{ backgroundImage: `url('${release.heroImage}')` }} />
      <div className="r6-get-inner">
        <img className="r6-get-icon" src="/logo-601.png" alt="" width="88" height="88" />
        <h2 className="r6-h2">Get Exhale {release.version}.</h2>
        <p className="r6-lede">Free and open source. One APK for Android 8.0 and later with the watch app inside, and a setup for Windows 10 and 11.</p>
        <div className="r6-actions">
          <a className="r6-btn" href={apk601(release)}>Download for Android</a>
          <a className="r6-btn r6-btn-ghost" href={setup601(release)}>Download for Windows</a>
        </div>
        <dl className="r6-facts">
          {release.facts.map((f) => <div key={f.label}><dt>{f.label}</dt><dd>{f.value}</dd></div>)}
        </dl>
        <details className="r6-all">
          <summary>Everything in {release.version}</summary>
          <div className="r6-all-grid">
            {release.everything.map((g) => (
              <div key={g.group}>
                <h3>{g.group}</h3>
                <ul>{g.items.map((item) => <li key={item}>{item}</li>)}</ul>
              </div>
            ))}
          </div>
        </details>
        <nav className="r6-earlier" aria-label="Earlier releases">
          {ALL_RELEASES.filter((r) => r !== release).map((other) => (
            <Link key={other.version} to={releasePath(other)}>Exhale {other.version}</Link>
          ))}
        </nav>
      </div>
    </section>
  )
}

export default function Release601({ release }) {
  const root = useRef(null)
  usePins(root)
  useScrollVars()

  useEffect(() => {
    const hash = window.location.hash.slice(1)
    const target = hash && document.getElementById(hash)
    const y = Number(new URLSearchParams(window.location.search).get('y'))
    if (target) target.scrollIntoView()
    else window.scrollTo({ top: Number.isFinite(y) ? y : 0, behavior: 'instant' })
  }, [])

  const p = release.page
  return (
    <div className="r6" ref={root}>
      <Header release={release} />
      <main>
        <Opening release={release} />
        <Film601 />
        <Connect data={p.relay} />
        <WatchSequence data={p.watch} />
        <Bento player={p.player} sound={p.sound} />
        <Update data={p.update} />
        <GetIt release={release} />
      </main>
      <SiteFooter />
    </div>
  )
}
