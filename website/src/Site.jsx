import { useEffect } from 'react'
import App from './App.jsx'
import Release from './pages/Release.jsx'
import ReleaseColorOS from './pages/ReleaseColorOS.jsx'
import Release506 from './pages/Release506.jsx'
import Release601 from './pages/Release601.jsx'
import Support from './pages/Support.jsx'
import { releaseByVersion } from './releases.js'
import { useRoute } from './router.jsx'

/**
 * Three pages, two string comparisons.
 *
 * `/release` without a version resolves to the current one, so the short URL
 * keeps working after the next release rather than rotting into a 404 — and any
 * path that is neither a release nor support is the home page, which is what a
 * marketing site should do with a typo.
 */
const isRelease = (path) => path === '/release' || path.startsWith('/release/')

/**
 * Which release a path is asking for.
 *
 * `/release` is always the newest one, so the short URL keeps working after the
 * next release rather than rotting into a link to an old announcement. An
 * unknown version falls through to the newest too: a typo should land on the
 * current release, not on a 404.
 */
const releaseFor = (path) =>
  releaseByVersion(path.replace(/^\/release\/?/, '').replace(/\/+$/, ''))
const isSupport = (path) => path === '/support' || path.startsWith('/support/')

/**
 * The title and the canonical link are the two things a crawler and a preview
 * card read, and neither follows a client-side navigation on its own.
 */
const HEAD = {
  home: {
    title: 'Exhale — a music player that breathes',
    description:
      'A fast, open-source music player for Android. Live liquid glass, lyrics on the beat, and color that follows your album art.',
    path: '/',
  },
  // Filled in per release below: the title, the description and the canonical
  // URL all name the version being read, not whichever one this file imported.
  release: null,
  support: {
    title: 'Exhale — support',
    description:
      'Report a bug, suggest an idea, or find the answer outright. Background playback, audio quality, lyrics, backups and updates, answered.',
    path: '/support',
  },
}

export default function Site() {
  const path = useRoute()
  const page = isRelease(path) ? 'release' : isSupport(path) ? 'support' : 'home'
  const release = page === 'release' ? releaseFor(path) : null

  useEffect(() => {
    const head =
      page === 'release'
        ? {
            title: `Exhale ${release.version} — release notes`,
            description: release.dek,
            path: `/release/${release.version}`,
          }
        : HEAD[page]
    document.title = head.title

    const set = (selector, attribute, value) => {
      const node = document.head.querySelector(selector)
      if (node) node.setAttribute(attribute, value)
    }

    set('meta[name="description"]', 'content', head.description)
    set('meta[property="og:title"]', 'content', head.title)
    set('meta[property="og:description"]', 'content', head.description)
    set('meta[name="twitter:title"]', 'content', head.title)
    set('meta[name="twitter:description"]', 'content', head.description)
    set('meta[property="og:url"]', 'content', `https://exhale.ozyern.me${head.path}`)
    set('link[rel="canonical"]', 'href', `https://exhale.ozyern.me${head.path}`)
  }, [page, release])

  // Keyed by version: moving from one release to another is a different page,
  // so it starts at the top with its own hero and its own reveals, rather than
  // swapping the text inside whatever the last one had scrolled to.
  if (page === 'release') {
    // 1.0.405 onwards are laid out like OPPO's ColorOS release pages; the earlier
    // announcements keep the document they were written as.
    // 1.0.506 is drawn in the key visual's own language, with its scroll-played stages.
    // 1.0.601 wears the same key-visual page around its own story: one library on every screen.
    if (release.layout === 'connect') return <Release601 release={release} key={release.version} />
    if (release.layout === 'aurum') return <Release506 release={release} key={release.version} />
    if (release.layout === 'coloros') return <ReleaseColorOS release={release} key={release.version} />
    return <Release release={release} key={release.version} />
  }
  if (page === 'support') return <Support />
  return <App />
}
