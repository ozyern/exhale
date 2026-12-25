import { useEffect, useMemo } from 'react'
import { APK_URL, RELEASES } from '../content.js'

/*
 * Where a link shared from Exhale lands when the phone didn't open it in the app itself.
 *
 * The app claims exhale.ozyern.me/watch, /playlist, /channel and /browse, verified against
 * /.well-known/assetlinks.json, so on most phones a tap never reaches this page. It does when
 * the link is opened inside another app's browser (chats, social apps), on a phone that has not
 * verified the domain yet, or where Exhale isn't installed. So: on Android, hand the link to the
 * app straight away on Exhale's own scheme, which needs no verified domain. Browsers that read
 * intent URLs come back here when nothing answers; the ones that ignore them get the plain
 * exhale:// link a moment later. Buttons cover everything else.
 *
 * The paths keep YouTube Music's shape (see ShareUtils.kt), so the same link with its host
 * swapped is the song on YouTube Music for someone without the app.
 */

/** How long an intent URL gets before the plain scheme is tried: the page is hidden by then if it worked. */
const INTENT_WAIT_MS = 900
const HOST = 'exhale.ozyern.me'

const isAndroid = () => /android/i.test(navigator.userAgent)
/** A page inside another app: a scheme it does not know replaces the page with an error. */
const isWebView = () => /; wv\)/.test(navigator.userAgent)

const KIND = {
  watch: 'song',
  playlist: 'playlist',
  channel: 'artist',
  browse: 'album',
}

export default function OpenInApp({ path }) {
  const links = useMemo(() => {
    const params = new URLSearchParams(window.location.search)
    const noApp = params.has('noapp')
    params.delete('noapp')
    const query = params.toString() ? `?${params}` : ''
    // Trailing slash as ShareUtils writes it, which the app reads either way.
    const target = `${path}${path === '/watch' || path === '/playlist' ? '/' : ''}${query}`
    // Where Chrome goes when Exhale isn't installed: back here, without trying again.
    const fallback = `https://${HOST}${target}${query ? '&' : '?'}noapp=1`
    return {
      noApp,
      kind: KIND[path.split('/')[1]] ?? 'link',
      intent:
        `intent://${HOST}${target}#Intent;scheme=exhale;action=android.intent.action.VIEW;category=android.intent.category.BROWSABLE;` +
        `S.browser_fallback_url=${encodeURIComponent(fallback)};end`,
      // For browsers that don't speak intent URLs. The app reads the path and the query from it.
      scheme: `exhale://${HOST}${target}`,
      youtubeMusic: `https://music.youtube.com${path}${query}`,
    }
  }, [path])

  useEffect(() => {
    document.title = 'Open in Exhale'
    const robots = document.createElement('meta')
    robots.name = 'robots'
    robots.content = 'noindex'
    document.head.appendChild(robots)
    return () => robots.remove()
  }, [])

  // Straight into the app on Android, unless this is the way back from not having it.
  useEffect(() => {
    if (!isAndroid() || links.noApp) return undefined
    window.location.href = links.intent
    if (isWebView()) return undefined
    const timer = setTimeout(() => {
      if (document.visibilityState === 'visible') window.location.href = links.scheme
    }, INTENT_WAIT_MS)
    return () => clearTimeout(timer)
  }, [links])

  const android = isAndroid()
  const button = {
    display: 'block',
    width: '100%',
    padding: '14px 20px',
    borderRadius: 999,
    fontSize: 17,
    fontWeight: 600,
    textAlign: 'center',
    textDecoration: 'none',
  }

  return (
    <main
      style={{
        minHeight: '100svh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 24,
        background: 'radial-gradient(120% 80% at 50% 0%, rgba(237,85,100,0.28), transparent 60%), #000',
        color: 'var(--ink)',
      }}
    >
      <div style={{ width: 'min(360px, 100%)', textAlign: 'center' }}>
        <img src="/logo.png" alt="" width={88} height={88} style={{ borderRadius: 22, margin: '0 auto 20px' }} />
        <h1 style={{ fontSize: 28, fontWeight: 700, margin: '0 0 8px' }}>
          {links.noApp ? 'Get Exhale to play this' : `Open this ${links.kind} in Exhale`}
        </h1>
        <p style={{ color: 'var(--grey)', fontSize: 16, lineHeight: 1.4, margin: '0 0 28px' }}>
          {links.noApp
            ? 'Exhale isn’t on this phone yet. Install it, then tap the link again, or listen on YouTube Music.'
            : 'Someone shared this from Exhale. If the app didn’t open, tap below.'}
        </p>
        <div style={{ display: 'grid', gap: 12 }}>
          {!links.noApp && (
            <a href={android && isWebView() ? links.intent : links.scheme} style={{ ...button, background: '#fff', color: '#000' }}>
              Open in Exhale
            </a>
          )}
          {(links.noApp || !android) && (
            <a href={android ? APK_URL : RELEASES} style={{ ...button, background: links.noApp ? '#fff' : 'var(--tile-lift)', color: links.noApp ? '#000' : 'var(--ink)' }}>
              Get Exhale
            </a>
          )}
          {links.noApp && (
            <a href={links.scheme} style={{ ...button, background: 'var(--tile-lift)', color: 'var(--ink)' }}>
              I have Exhale, open it
            </a>
          )}
          <a href={links.youtubeMusic} style={{ ...button, background: 'var(--tile-lift)', color: 'var(--ink)' }}>
            Listen on YouTube Music
          </a>
        </div>
      </div>
    </main>
  )
}
