import { useEffect } from 'react'
import { SiteFooter } from '../components/Chrome.jsx'
import { Link } from '../router.jsx'
import { ALL_RELEASES, releasePath, tagUrl } from '../releases.js'
import { REPO } from '../content.js'
import { useReveals } from '../hooks.js'
import { BigLine, Beats, Header, useScrollVars } from './Release506.jsx'
import '../components/keyhero.css'
import '../release506.css'
import '../release601.css'

/*
 * The 1.0.601 page.
 *
 * It wears 1.0.506's key-visual page — the black stage, the light ribbons behind the hero, the
 * chapter row that sticks, one enormous line per chapter that brightens as it crosses the middle —
 * so the two read as one series. Its story is its own: one library across a phone, a PC and now a
 * watch. The hero's light is `release.heroImage`, so the release's own key art drops in by
 * changing one line in release601.js.
 *
 * It leads with words rather than screenshots: 1.0.601's captures are not on the site yet, and an
 * earlier release's screens would show an app this one no longer is.
 */

const apkUrl = (release) => `${REPO}/releases/download/v${release.version}/exhale-universal-gms.apk`

function Hero({ release }) {
  return (
    <section className="a6-hero" data-pin>
      <div className="a6-hero-stage">
        <div className="a6-hero-bg" aria-hidden="true" style={{ backgroundImage: `url('${release.heroImage}')` }} />
        <div className="a6-hero-vignette" aria-hidden="true" />

        <div className="a6-hero-kv">
          <p className="kh-plain-num a6-hero-num">{release.code}</p>
          <h1 className="kh-plain-name">Exhale</h1>
          <p className="kh-plain-line">What’s new in {release.version}</p>
        </div>

        <div className="a6-hero-lockup">
          <p className="a6-eyebrow">{release.eyebrow} · {release.date}</p>
          <h2 className="a6-hero-title">
            <span>{release.tagline[0]}</span> <span className="a6-gold">{release.tagline[1]}</span>
          </h2>
          <p className="a6-hero-dek">{release.dek}</p>
          <div className="a6-hero-actions">
            <a className="kh-pill kh-pill-primary" href="#get">Get {release.version}</a>
            <a className="kh-pill kh-pill-secondary" href="#connect">See what’s new</a>
          </div>
        </div>

        <div className="a6-scroll-cue" aria-hidden="true"><span /></div>
      </div>
    </section>
  )
}

/** Exhale Connect: the release's headline, with the key visual's laptop holding the stage. */
function Connect({ data }) {
  return (
    <section className="a6-chapter a6-win" id="connect">
      <div className="a6-pin a6-win-pin" data-pin>
        <div className="a6-pin-stage">
          <p className="a6-win-intro">{data.intro}</p>
          <p className="a6-eyebrow">{data.eyebrow}</p>
          <h2 className="a6-pin-title">{data.line}</h2>
          <p className="a6-win-lede">{data.lede}</p>
          <div className="a6-laptop">
            <img src="/hero/oppo_dev_tablet_left.png" alt="" aria-hidden="true" loading="lazy" decoding="async" />
          </div>
        </div>
      </div>
      <Beats beats={data.beats} />
    </section>
  )
}

/** A chapter that is a line and its beats; the rings stand in for a device where there is none. */
function Chapter({ id, data, rings = false }) {
  return (
    <section className="a6-chapter" id={id}>
      <BigLine eyebrow={data.eyebrow}>{data.line}</BigLine>
      {rings ? (
        <div className="a6-split">
          <div className="a6-split-device">
            <div className="a6-rings" aria-hidden="true">
              <span /><span /><span /><span />
            </div>
          </div>
          <Beats beats={data.beats} />
        </div>
      ) : (
        <Beats beats={data.beats} />
      )}
    </section>
  )
}

function Sound({ data }) {
  return (
    <section className="a6-chapter" id="sound">
      <BigLine eyebrow={data.eyebrow}>{data.line}</BigLine>
      <div className="a6-bento">
        {data.tiles.map((t) => (
          <div className="a6-tile reveal" key={t.t}>
            <p className="a6-tile-stat">{t.stat}</p>
            <h3>{t.t}</h3>
            <p>{t.b}</p>
          </div>
        ))}
      </div>
    </section>
  )
}

/** The lyric line lights a word at a time as the stage plays, then the beats. */
function Lyrics({ data }) {
  const words = data.line
  return (
    <section className="a6-chapter a6-lyrics" id="lyrics">
      <div className="a6-pin" data-pin style={{ '--n': words.length }}>
        <div className="a6-pin-stage">
          <p className="a6-eyebrow">{data.eyebrow}</p>
          <p className="a6-lyric-line" aria-label={words.join(' ')}>
            {words.map((w, i) => (
              <span key={`${w}-${i}`} className="a6-word" style={{ '--i': i }} aria-hidden="true">{w}</span>
            ))}
          </p>
        </div>
      </div>
      <Beats beats={data.beats} />
    </section>
  )
}

function GetIt({ release }) {
  return (
    <section className="a6-chapter a6-get" id="get">
      <BigLine eyebrow={`Get ${release.version}`}>Free. Open source. Yours.</BigLine>
      <div className="a6-get-cards">
        <a className="a6-get-card reveal" href={apkUrl(release)} target="_blank" rel="noreferrer">
          <p className="a6-eyebrow">Android · Wear OS</p>
          <h3>Exhale for Android</h3>
          <p>One universal APK for Android 8.0 and later, with Exhale for Wear OS inside it. Installs over 1.0.506 as an ordinary update.</p>
          <span className="kh-pill kh-pill-primary">Download</span>
        </a>
        <a className="a6-get-card reveal" href={tagUrl(REPO, release)} target="_blank" rel="noreferrer">
          <p className="a6-eyebrow">Windows</p>
          <h3>Exhale for Windows</h3>
          <p>For Windows 10 and 11, from the same release. Pair it with your phone from Settings → Connected devices.</p>
          <span className="kh-pill kh-pill-secondary">Get it on GitHub</span>
        </a>
      </div>

      <dl className="a6-facts reveal">
        {release.facts.map((f) => (
          <div key={f.label}>
            <dt>{f.label}</dt>
            <dd>{f.value}</dd>
          </div>
        ))}
      </dl>

      <div className="a6-all reveal" id="everything">
        <h3 className="a6-all-h">Everything in {release.version}</h3>
        <div className="a6-all-grid">
          {release.everything.map((g) => (
            <div key={g.group}>
              <p className="a6-eyebrow">{g.group}</p>
              <ul>
                {g.items.map((item) => <li key={item}>{item}</li>)}
              </ul>
            </div>
          ))}
        </div>
      </div>

      <div className="a6-more">
        {ALL_RELEASES.filter((r) => r !== release).map((other) => (
          <Link className="a6-more-card reveal" to={releasePath(other)} key={other.version}>
            <span>Earlier release</span>
            <b>Exhale {other.version}</b>
            <i>{other.date}</i>
          </Link>
        ))}
      </div>
    </section>
  )
}

export default function Release601({ release }) {
  useReveals()
  useScrollVars()

  useEffect(() => {
    const hash = window.location.hash.slice(1)
    const target = hash && document.getElementById(hash)
    const y = Number(new URLSearchParams(window.location.search).get('y'))
    if (target) target.scrollIntoView()
    else window.scrollTo({ top: Number.isFinite(y) ? y : 0, behavior: 'instant' })
  }, [])

  return (
    <div id="top" className="a6 a6-vi">
      <Header chapters={release.chapters} version={release.version} />
      <main>
        <Hero release={release} />
        <Connect data={release.connect} />
        <Chapter id="watch" data={release.watch} rings />
        <Chapter id="player" data={release.player} />
        <Sound data={release.sound} />
        <Lyrics data={release.lyrics} />
        <Chapter id="update" data={release.update} />
        <GetIt release={release} />
      </main>
      <SiteFooter />
    </div>
  )
}
