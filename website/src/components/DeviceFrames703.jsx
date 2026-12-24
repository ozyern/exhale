import { useState } from 'react'

/**
 * Museum-grade machined titanium & gunmetal hardware frames for Exhale 703.
 *
 * - Mobile frames: strictly locked to `aspect-ratio: 9 / 20.1` (20.1:9 QHD+)
 * - Desktop frames: strictly locked to `aspect-ratio: 16 / 9`
 * - Zero third-party traffic-light dots or hardware trademarks.
 *
 * Manifest-driven: renders crisp responsive WebP assets when available in
 * `public/shots/703/manifest.json`, or a refined obsidian-glass placeholder
 * labeled with its exact target filename (zero 404 console errors).
 */
function SlotMedia({ shot, availableMap, eager = false, isMobile = false }) {
  const [failed, setFailed] = useState(false)
  const isReady = Boolean(shot && availableMap?.[shot.filename] && !failed)

  if (!isReady) {
    return (
      <div
        className={`e7-slot ${isMobile ? 'e7-slot-mobile' : 'e7-slot-desktop'}`}
        role="img"
        aria-label={shot?.alt ?? 'Media slot'}
      >
        <div className="e7-slot-top">
          <span>{isMobile ? '7:03' : 'EXHALE 703'}</span>
          <span>{shot?.ratioLabel ?? (isMobile ? '20.1:9' : '16:9')}</span>
        </div>

        <div className="e7-slot-center">
          <img src="/logo-703-256.webp" alt="" width="40" height="40" />
          <p className="e7-slot-title">{shot?.label ?? 'Preview Slot'}</p>
          <code className="e7-slot-file">{shot?.filename ?? 'asset.webp'}</code>
        </div>

        <div className="e7-slot-foot">
          <span className="e7-slot-pill">{shot?.kicker ?? 'Media slot'}</span>
        </div>
      </div>
    )
  }

  const smallSrc = shot.src.replace(/\.webp$/, isMobile ? '-720.webp' : '-1080.webp')
  const hasResponsiveVariant = Boolean(availableMap?.[shot.filename]?.responsive)

  return (
    <img
      src={shot.src}
      srcSet={
        hasResponsiveVariant
          ? `${smallSrc} ${isMobile ? '720w' : '1080w'}, ${shot.src} ${shot.width}w`
          : undefined
      }
      sizes={isMobile ? '(max-width: 760px) 248px, 310px' : '(max-width: 1020px) 92vw, 960px'}
      alt={shot.alt}
      width={shot.width}
      height={shot.height}
      loading={eager ? 'eager' : 'lazy'}
      decoding={eager ? 'sync' : 'async'}
      onError={() => setFailed(true)}
    />
  )
}

/** Machined gunmetal-titanium phone frame (strict 20.1:9 screen opening). */
export function PhoneFrame703({ shot, availableMap, eager = false, className = '', children }) {
  return (
    <div className={`e7-hw-phone ${className}`}>
      <i className="e7-hw-key-vol" aria-hidden="true" />
      <i className="e7-hw-key-pwr" aria-hidden="true" />
      <div className="e7-hw-phone-bezel">
        <div className="e7-hw-phone-screen">
          <SlotMedia shot={shot} availableMap={availableMap} eager={eager} isMobile />
          <i className="e7-hw-glare" aria-hidden="true" />
        </div>
      </div>
      {children}
    </div>
  )
}

/** Machined aluminum desktop laptop frame (strict 16:9 display, zero third-party dots). */
export function LaptopFrame703({ shot, availableMap, eager = false, className = '' }) {
  return (
    <div className={`e7-hw-laptop ${className}`}>
      <div className="e7-hw-lid">
        <div className="e7-hw-display">
          <SlotMedia shot={shot} availableMap={availableMap} eager={eager} isMobile={false} />
          <i className="e7-hw-glare" aria-hidden="true" />
        </div>
      </div>
      <i className="e7-hw-base" aria-hidden="true" />
    </div>
  )
}

/** Frameless widescreen cinema display stage (strict 16:9). */
export function CinemaDisplay703({ shot, availableMap, label, eager = false, className = '' }) {
  return (
    <div className={`e7-hw-display-frame ${className}`}>
      <div className="e7-hw-display-inner">
        <SlotMedia shot={shot} availableMap={availableMap} eager={eager} isMobile={false} />
        <i className="e7-hw-glare" aria-hidden="true" />
      </div>
      {label ? <span className="e7-hw-display-tag">{label}</span> : null}
    </div>
  )
}
