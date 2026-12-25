import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

/**
 * GitHub Pages has no rewrite rule, so a deep link like /release/1.0.203 is a
 * 404 as far as it is concerned. Pages serves 404.html for those, and if that
 * file is the app, the router picks the path up and renders the right page —
 * with a 404 status the crawler sees and the reader never does.
 *
 * It has to be a copy of the *built* index.html rather than a file in public/,
 * because the asset filenames are hashed and only exist after the bundle does.
 */
const pagesFallback = () => ({
  name: 'exhale-pages-fallback',
  apply: 'build',
  closeBundle() {
    const dist = resolve(import.meta.dirname, 'dist')
    copyFileSync(resolve(dist, 'index.html'), resolve(dist, '404.html'))

    // Shared songs and playlists get a real page: chat apps skip the preview card of a 404, and some
    // phone browsers replace one with an error of their own.
    const shared = readFileSync(resolve(dist, 'index.html'), 'utf8')
      .replace(/<title>[^<]*<\/title>/, '<title>Open in Exhale</title>')
      .replace(/<meta name="robots"[^>]*>/, '<meta name="robots" content="noindex" />')
      .replace(/<link rel="canonical"[^>]*>\s*/, '')
      .replace(/(<meta (?:property="og|name="twitter):title" content=")[^"]*/g, '$1Shared from Exhale')
      .replace(/(<meta\s+(?:property="og|name="twitter):description"\s+content=")[^"]*/g, '$1Tap to listen in Exhale.')
      .replace(/<meta (?:property="og|name="twitter):url"[^>]*>\s*/g, '')
    // A release page people share needs its own title and picture in the preview card.
    const title = 'Exhale 710 — The Holiday Update'
    const about = 'The Fruitcake theme, the Espresso record player, clean audio at full volume and stricter lyrics, on Android and Windows.'
    const page710 = readFileSync(resolve(dist, 'index.html'), 'utf8')
      .replace(/<link[^>]*rel="preload"[^>]*href="\/(?:hero|710)\/[^>]*>\s*/g, '')
      .replace(/<title>[^<]*<\/title>/, `<title>${title}</title>`)
      .replace(/(<link rel="canonical" href=")[^"]*/, '$1https://exhale.ozyern.me/710')
      .replace(/(<meta (?:property="og|name="twitter):title" content=")[^"]*/g, `$1${title}`)
      .replace(/(<meta\s+(?:property="og:|name="twitter:|name=")description"\s+content=")[^"]*/g, `$1${about}`)
      .replace(/(<meta (?:property="og|name="twitter):url" content=")[^"]*/g, '$1https://exhale.ozyern.me/710')
      .replace(/(<meta (?:property="og|name="twitter):image" content=")[^"]*/g, '$1https://exhale.ozyern.me/710/og.jpg')
      .replace(/(<meta property="og:image:alt" content=")[^"]*/, '$1A clear record full of red and green glitter, under the words Exhale 710.')
    mkdirSync(resolve(dist, '710'), { recursive: true })
    writeFileSync(resolve(dist, '710', 'index.html'), page710)

    for (const route of ['watch', 'playlist']) {
      mkdirSync(resolve(dist, route), { recursive: true })
      writeFileSync(resolve(dist, route, 'index.html'), shared)
    }
  },
})

export default defineConfig({
  plugins: [react(), tailwindcss(), pagesFallback()],
  // Served from the root of a custom domain (exhale.ozyern.me), not from
  // /Exhale/ — so the base stays '/'. If this ever moves to a project page
  // without the CNAME, this is the one line that has to change.
  base: '/',
  // The 710 page reads its notes from .github/release-notes.
  server: { fs: { allow: ['..'] } },
  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    sourcemap: false,
  },
})
