import { lazy, Suspense, useEffect } from 'react'
import { releaseByVersion } from '../releases.js'
import { updateHeadMeta } from '../lib/meta.js'

const Release = lazy(() => import('./Release.jsx'))
const ReleaseColorOS = lazy(() => import('./ReleaseColorOS.jsx'))
const Release506 = lazy(() => import('./Release506.jsx'))
const Release601 = lazy(() => import('./Release601.jsx'))

const releaseFor = (path) =>
  releaseByVersion(path.replace(/^\/release\/?/, '').replace(/\/+$/, ''))

export default function ReleaseRoute({ path }) {
  const release = releaseFor(path)

  useEffect(() => {
    updateHeadMeta({
      title: `Exhale ${release.version} — release notes`,
      description: release.dek,
      path: `/release/${release.version}`,
      type: 'article',
    })
  }, [release])

  let body
  if (release.layout === 'connect') body = <Release601 release={release} key={release.version} />
  else if (release.layout === 'aurum') body = <Release506 release={release} key={release.version} />
  else if (release.layout === 'coloros') body = <ReleaseColorOS release={release} key={release.version} />
  else body = <Release release={release} key={release.version} />

  return (
    <Suspense fallback={<div className="route-loading" aria-busy="true" />}>
      {body}
    </Suspense>
  )
}
