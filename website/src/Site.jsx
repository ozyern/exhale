import { lazy, Suspense, useEffect } from 'react'
import App from './App.jsx'
import { updateHeadMeta } from './lib/meta.js'
import { useRoute } from './router.jsx'

const ReleaseRoute = lazy(() => import('./pages/ReleaseRoute.jsx'))
const Release710 = lazy(() => import('./pages/Release710.jsx'))
const Release703 = lazy(() => import('./pages/Release703.jsx'))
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
const is710 = (path) => path === '/710' || path === '/release/1.0.710' || path === '/release/710'
const is703 = (path) => path === '/703' || path === '/release/1.0.703' || path === '/release/703'
const is601 = (path) => path === '/601'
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
      'A free, open-source music player for Android, Windows, and Wear OS. Hi-Res Lossless FLAC, bit-perfect USB DAC output, word-synced lyrics, and live liquid glass that follows your album art.',
    path: '/',
    type: 'website',
  },
  release710: {
    title: 'Exhale 710 — The Holiday Update',
    description:
      'Exhale 1.0.710 for Android and Windows: the Fruitcake theme, the Espresso record player, clean audio at full volume, stricter lyrics and six new lyric stages.',
    path: '/710',
    type: 'article',
  },
  release703: {
    title: 'Exhale 703 — What’s new in 1.0.703',
    description:
      'Discover Exhale 1.0.703: dark emerald and candlelit gold theme, bit-perfect audio output, reborn desktop player, floating cinema video, Immersive Lyrics, and synced Sound Chem.',
    path: '/703',
    type: 'article',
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
  const page = isAppLink(path)
    ? 'open'
    : is710(path)
      ? 'release710'
      : is703(path)
        ? 'release703'
        : is601(path) || isRelease(path)
          ? 'release'
          : isSupport(path)
            ? 'support'
            : 'home'

  useEffect(() => {
    if (page !== 'release' && page !== 'open') updateHeadMeta(HEAD[page])
  }, [page])

  if (page === 'release710') {
    return (
      <Suspense fallback={<div className="route-loading" aria-busy="true" />}>
        <Release710 />
      </Suspense>
    )
  }

  if (page === 'release703') {
    return (
      <Suspense fallback={<div className="route-loading" aria-busy="true" />}>
        <Release703 />
      </Suspense>
    )
  }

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
        <ReleaseRoute path={is601(path) ? '/release/1.0.601' : path} />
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
