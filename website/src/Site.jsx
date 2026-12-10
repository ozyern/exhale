import { lazy, Suspense, useEffect } from 'react'
import App from './App.jsx'
import { updateHeadMeta } from './lib/meta.js'
import { useRoute } from './router.jsx'

const ReleaseRoute = lazy(() => import('./pages/ReleaseRoute.jsx'))
const Support = lazy(() => import('./pages/Support.jsx'))
const OpenInApp = lazy(() => import('./pages/OpenInApp.jsx'))

/** Links shared from the app (ShareUtils.kt): handed to the app, or to YouTube Music without it. */
const isAppLink = (path) =>
  path === '/watch' || path === '/playlist' || path.startsWith('/channel/') || path.startsWith('/browse/')

/**
 * Three pages, two string comparisons.
 *
 * `/release` without a version resolves to the current one, so the short URL
 * keeps working after the next release rather than rotting into a 404 — and any
 * path that is neither a release nor support is the home page, which is what a
 * marketing site should do with a typo.
 */
const isRelease = (path) => path === '/release' || path.startsWith('/release/')
const isSupport = (path) => path === '/support' || path.startsWith('/support/')

/**
 * The title and the canonical link are the two things a crawler and a preview
 * card read, and neither follows a client-side navigation on its own.
 */
const HEAD = {
  home: {
    title: 'Exhale — a music player that breathes',
    description:
      'A fast, open-source music player for Android, Windows, and Wear OS. Live liquid glass, word-synced lyrics on the beat, lossless playback, and color that follows your album art.',
    path: '/',
    type: 'website',
  },
  support: {
    title: 'Exhale — support',
    description:
      'Report a bug, suggest an idea, or find the answer outright. Background playback, audio quality, lyrics, backups and updates, answered.',
    path: '/support',
    type: 'website',
  },
}

export default function Site() {
  const path = useRoute()
  const page = isAppLink(path) ? 'open' : isRelease(path) ? 'release' : isSupport(path) ? 'support' : 'home'

  useEffect(() => {
    if (page !== 'release' && page !== 'open') updateHeadMeta(HEAD[page])
  }, [page])

  if (page === 'open') {
    return (
      <Suspense fallback={<div className="route-loading" aria-busy="true" />}>
        <OpenInApp path={path} />
      </Suspense>
    )
  }

  if (page === 'release') {
    return (
      <Suspense fallback={<div className="route-loading" aria-busy="true" />}>
        <ReleaseRoute path={path} />
      </Suspense>
    )
  }
  if (page === 'support') {
    return (
      <Suspense fallback={<div className="route-loading" aria-busy="true" />}>
        <Support />
      </Suspense>
    )
  }
  return <App />
}
