/* Exhale 1.0.710: links, clips and the notes, which are read from .github/release-notes/v1.0.710.md. */
import raw from '../../.github/release-notes/v1.0.710.md?raw'

export const VERSION_710 = '1.0.710'
export const REPO_URL = 'https://github.com/ozyern/exhale'
export const RELEASES_URL = `${REPO_URL}/releases`

const file = (name) => `${RELEASES_URL}/download/v${VERSION_710}/${name}`
export const APK_710_URL = file(`Exhale-${VERSION_710}.apk`)
export const WIN_710_URL = file(`Exhale-Setup-${VERSION_710}.exe`)

/** Recordings of 1.0.710, `public/710/<name>.mp4` with its first frame beside it. */
const clip = (name, width, height, label) => ({
  src: `/710/${name}.mp4`,
  poster: `/710/${name}-0.webp`,
  width,
  height,
  label,
})

export const CLIPS = {
  lib: clip('lib', 720, 1608, 'The Library on a phone in Fruitcake, snow drifting over crimson.'),
  libBlack: clip('lib-black', 720, 1608, 'The same Library in Pure Black.'),
  home: clip('home', 1600, 900, 'Home on Windows in Fruitcake, dotted snowflakes behind the shelves.'),
  homeBlack: clip('home-black', 1600, 900, 'The same Home in Pure Black.'),
  open: clip('open', 720, 1608, 'The cover lifts out of the dock and becomes the record.'),
  espresso: clip('espresso', 720, 1608, 'The Espresso player with the clear fruitcake pressing turning under the arm.'),
  land: clip('land', 1440, 644, 'Espresso with the phone held sideways: the record on the left, the controls on the right.'),
  badge: clip('badge', 720, 1608, 'Tapping the badge opens a card: Hi-Res Lossless, FLAC, 24-bit, 44.1 kHz, stereo, 2116 kbps.'),
  lyrics: clip('lyrics', 720, 1608, 'Lyrics on a phone, each word lighting up as it is sung.'),
  sleeve: clip('sleeve', 1600, 900, 'Vintage Vinyl lyrics on Windows, set beside the turning record.'),
  rail: clip('rail', 1600, 900, 'The Windows sidebar folding into a floating rail of icons and covers.'),
  constellation: clip('constellation', 1600, 900, 'Constellation: each sung word becomes a star joined to the last.'),
  highlighter: clip('highlighter', 1600, 900, 'Editorial Highlighter: a marker runs under each line as it is sung.'),
}

const [, ...sections] = raw.replace(/\r/g, '').trim().split(/\n### /)

export const NOTES_710 = sections.map((section) => {
  const [title, ...lines] = section.split('\n')
  return {
    title,
    items: lines.filter((line) => line.startsWith('- ')).map((line) => line.slice(2)),
  }
})
