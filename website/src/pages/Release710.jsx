import { useEffect, useRef, useState } from 'react'
import { prefersReducedMotion, useOnScreen } from '../hooks.js'
import {
  APK_710_URL,
  CLIPS,
  INTRO_710,
  NOTES_710,
  RELEASES_URL,
  REPO_URL,
  VERSION_710,
  WIN_710_URL,
} from '../release710.js'
import { Link } from '../router.jsx'
import '../exhale710.css'

const NAV = [
  ['theme', 'Theme'],
  ['espresso', 'Espresso'],
  ['sound', 'Sound'],
  ['lyrics', 'Lyrics'],
  ['film', 'Film'],
  ['notes', 'Notes'],
]

/** A silent recording that loads as it comes near and only plays while it is on screen. */
function Clip({ clip, frame = '' }) {
  const ref = useRef(null)
  const live = useOnScreen(ref, '120px 0px')

  useEffect(() => {
    const video = ref.current
    if (!video) return
    if (live && !prefersReducedMotion()) video.play().catch(() => {})
    else video.pause()
  }, [live, clip])

  return (
    <div className={`x7-frame ${frame}`}>
      <video
        ref={ref}
        key={clip.src}
        src={clip.src}
        poster={clip.poster}
        width={clip.width}
        height={clip.height}
        aria-label={clip.label}
        muted
        loop
        playsInline
        preload="none"
      />
    </div>
  )
}

/** The needle drops once, then the record rests under the title. */
function Hero() {
  const video = useRef(null)
  const [still, setStill] = useState(prefersReducedMotion)

  useEffect(() => {
    video.current?.play().catch(() => setStill(true))
  }, [])

  return (
    <section className="x7-hero" id="top">
      {still ? (
        <img className="x7-hero-art" src="/710/hero.webp" alt="" width="1920" height="1080" />
      ) : (
        <video
          ref={video}
          className="x7-hero-art"
          src="/710/hero.mp4"
          muted
          playsInline
          preload="auto"
          aria-hidden="true"
          onError={() => setStill(true)}
        />
      )}
      <div className="x7-hero-text">
        <h1>Exhale 710</h1>
        <p>The Holiday Update, for Android and Windows.</p>
        <Downloads />
      </div>
    </section>
  )
}

function Downloads() {
  return (
    <div className="x7-actions">
      <a className="x7-btn x7-btn-main" href={APK_710_URL}>
        Download for Android
      </a>
      <a className="x7-btn" href={WIN_710_URL}>
        Download for Windows
      </a>
    </div>
  )
}

/** `*title*` and `code`, the only two marks the notes use. */
const inline = (text) =>
  text.split(/(\*[^*]+\*|`[^`]+`)/).map((part, i) => {
    if (/^\*.+\*$/.test(part)) return <em key={i}>{part.slice(1, -1)}</em>
    if (/^`.+`$/.test(part)) return <code key={i}>{part.slice(1, -1)}</code>
    return part
  })

function Points({ items }) {
  return (
    <dl className="x7-points">
      {items.map(([lead, body]) => (
        <div key={lead}>
          <dt>{lead}</dt>
          <dd>{body}</dd>
        </div>
      ))}
    </dl>
  )
}

export default function Release710() {
  const [black, setBlack] = useState(false)

  useEffect(() => {
    const { backgroundColor } = document.body.style
    document.body.style.backgroundColor = black ? '#000' : '#14040a'
    return () => {
      document.body.style.backgroundColor = backgroundColor
    }
  }, [black])

  return (
    <div className="x7" data-ground={black ? 'black' : 'velvet'}>
      <header className="x7-head">
        <a className="x7-brand" href="#top">
          <img src="/710/icon.webp" alt="" width="28" height="28" />
          Exhale 710
        </a>
        <nav aria-label="On this page">
          {NAV.map(([id, label]) => (
            <a key={id} href={`#${id}`}>
              {label}
            </a>
          ))}
        </nav>
        <a className="x7-btn x7-btn-small" href="#get">
          Download
        </a>
      </header>

      <main>
        <Hero />

        <p className="x7-intro">{INTRO_710}</p>

        <section className="x7-section" id="theme">
          <div className="x7-top">
            <div>
              <h2>Fruitcake, everywhere.</h2>
              <p>
                Snowflakes knitted from small round dots, ivory and champagne on crimson velvet, behind every page on
                both platforms.
              </p>
            </div>
            <div className="x7-switch" role="group" aria-label="Background">
              <button type="button" aria-pressed={!black} onClick={() => setBlack(false)}>
                Crimson
              </button>
              <button type="button" aria-pressed={black} onClick={() => setBlack(true)}>
                Pure Black
              </button>
            </div>
          </div>
          <div className="x7-pair">
            <Clip clip={black ? CLIPS.homeBlack : CLIPS.home} frame="is-window" />
            <Clip clip={black ? CLIPS.libBlack : CLIPS.lib} frame="is-phone" />
          </div>
          <Points
            items={[
              ['Snow, if you want it', 'Subtle, Festive or Off. On Windows it moves out of the way of the pointer.'],
              ['Its own icon', 'It arrives with the theme, and your old one comes back when you leave.'],
              ['Yours stays yours', 'New installs start in Fruitcake. If Exhale is already set up, nothing changes until you pick it.'],
            ]}
          />
        </section>

        <section className="x7-section x7-split" id="espresso">
          <div className="x7-copy">
            <h2>Your song, on a turntable.</h2>
            <p>
              Espresso swaps the cover for a record: grooves, a label cut from the artwork, and a tonearm that follows
              the song across it.
            </p>
            <Points
              items={[
                ['From the dock to the deck', 'On Android the cover lifts out of the dock, rounds into the label and becomes the record. It folds back the same way.'],
                ['A pressing of its own', <>Songs from Sabrina Carpenter&rsquo;s <em>fruitcake</em> play on clear vinyl full of red and green glitter.</>],
                ['Try before you apply', 'Player Design is now a full page with a live preview of every player.'],
              ]}
            />
          </div>
          <div className="x7-phones">
            <Clip clip={CLIPS.open} frame="is-phone" />
            <Clip clip={CLIPS.espresso} frame="is-phone" />
          </div>
          <div className="x7-wide">
            <Clip clip={CLIPS.land} frame="is-phone is-land" />
            <p>Turn the phone and the deck turns with it. Foldables and tabletop get layouts of their own.</p>
          </div>
        </section>

        <section className="x7-section x7-split is-flipped" id="sound">
          <div className="x7-copy">
            <h2>Know what you&rsquo;re hearing.</h2>
            <p>
              Every song has a quality badge, lossless or not. Tap it for the codec, bit depth, sample rate, channels
              and bitrate.
            </p>
            <Points
              items={[
                ['Loud, without the clipping', '32-bit float processing, automatic equalizer headroom and a limiter that holds peaks at \u22121.0 dBTP on Android. Windows gets a limiter in shared mode.'],
                ['Bit-perfect left alone', 'Bit-perfect and exclusive output pass through untouched.'],
                ['Songs that keep playing', 'Streams recover on their own from expired links, network switches and connections that hang.'],
                ['Smarter DJ mixes', 'On Android the next song is matched in tempo, locked to the beat and blended in to suit the pair.'],
              ]}
            />
          </div>
          <div className="x7-phones">
            <Clip clip={CLIPS.badge} frame="is-phone" />
          </div>
        </section>

        <section className="x7-section" id="lyrics">
          <div className="x7-top">
            <div>
              <h2>The right words, on the beat.</h2>
              <p>
                More than ten sources, each checked against the title, artist, version and length. Anything over 8
                seconds off is refused.
              </p>
            </div>
          </div>
          <div className="x7-pair">
            <Clip clip={CLIPS.sleeve} frame="is-window" />
            <Clip clip={CLIPS.lyrics} frame="is-phone" />
          </div>
          <Points
            items={[
              ['Vintage Vinyl', 'An optional style that sets lyrics like the notes on a record sleeve.'],
              ['Lyric Moments', 'Save the lines you love and keep them in your Library as cards, on Android.'],
              ['Your own files', <>Exhale reads <code>.lrc</code> files next to your songs, and remembers the source you pick.</>],
            ]}
          />

          <h3 className="x7-stages-title">Six new stages for them</h3>
          <div className="x7-stages">
            <figure>
              <Clip clip={CLIPS.constellation} frame="is-window" />
              <figcaption>Constellation</figcaption>
            </figure>
            <figure>
              <Clip clip={CLIPS.highlighter} frame="is-window" />
              <figcaption>Editorial Highlighter</figcaption>
            </figure>
          </div>
          <p className="x7-stages-rest">
            And Perimeter Night, Tactile Bubbles, Kinetic Poster and Spotlight Stage, on Android and Windows, with
            controls for intensity, glow and motion.
          </p>
        </section>

        <section className="x7-section" id="film">
          <h2>Watch the film.</h2>
          <div className="x7-frame is-window">
            <video
              src="/media/film-710.mp4"
              poster="/710/film.webp"
              width="1920"
              height="1080"
              controls
              playsInline
              preload="none"
              aria-label="Exhale 710, the 41 second film"
            />
          </div>
        </section>

        <section className="x7-get" id="get">
          <img src="/710/icon.webp" alt="" width="112" height="112" />
          <h2>Get Exhale 710.</h2>
          <p>
            Free and open source. Install it over 1.0.703 and your library, likes, history, downloads and settings
            carry straight over.
          </p>
          <Downloads />
        </section>

        <section className="x7-section x7-notes" id="notes">
          <h2>Everything in {VERSION_710}</h2>
          <div>
            {NOTES_710.map(({ title, items }, i) => (
              <details key={title} open={i === 0}>
                <summary>{title}</summary>
                <ul>
                  {items.map((item) => (
                    <li key={item}>{inline(item)}</li>
                  ))}
                </ul>
              </details>
            ))}
          </div>
        </section>
      </main>

      <footer className="x7-foot">
        <span>&copy; {new Date().getFullYear()} Exhale, GPL-3.0</span>
        <nav aria-label="Site">
          <Link to="/">Home</Link>
          <Link to="/703">Exhale 703</Link>
          <Link to="/support">Support</Link>
          <a href={RELEASES_URL}>Releases</a>
          <a href={REPO_URL}>Source</a>
        </nav>
      </footer>
    </div>
  )
}
