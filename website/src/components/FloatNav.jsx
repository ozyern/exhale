import { useEffect, useRef, useState } from 'react'

/**
 * The floating menu: a glass capsule that stays with you down the page. The lit pill slides to
 * the section being read. On a phone the sections fold into a panel under the capsule.
 */
export default function FloatNav({ items, brand, children }) {
  const [active, setActive] = useState(null)
  const [open, setOpen] = useState(false)
  const [pill, setPill] = useState(null)
  const header = useRef(null)
  const links = useRef({})

  useEffect(() => {
    let frame = 0
    const read = () => {
      frame = 0
      const line = window.innerHeight * 0.4
      let current = null
      for (const [id] of items) {
        const node = document.getElementById(id)
        if (node && node.getBoundingClientRect().top <= line) current = id
      }
      setActive(current)
    }
    const onScroll = () => {
      if (!frame) frame = requestAnimationFrame(read)
    }
    read()
    window.addEventListener('scroll', onScroll, { passive: true })
    window.addEventListener('resize', onScroll)
    return () => {
      window.removeEventListener('scroll', onScroll)
      window.removeEventListener('resize', onScroll)
      if (frame) cancelAnimationFrame(frame)
    }
  }, [items])

  useEffect(() => {
    const place = () => {
      const node = links.current[active]
      setPill(node && node.offsetWidth ? { x: node.offsetLeft, w: node.offsetWidth } : null)
    }
    place()
    document.fonts?.ready.then(place)
    window.addEventListener('resize', place)
    return () => window.removeEventListener('resize', place)
  }, [active])

  useEffect(() => {
    if (!open) return undefined
    const away = (event) => {
      if (!header.current?.contains(event.target)) setOpen(false)
    }
    const onKey = (event) => {
      if (event.key === 'Escape') setOpen(false)
    }
    document.addEventListener('pointerdown', away)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('pointerdown', away)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const label = items.find(([id]) => id === active)?.[1] ?? 'Menu'

  return (
    <header className="x7-head" ref={header} data-open={open}>
      <div className="x7-bar">
        {brand}
        <nav className="x7-links" aria-label="On this page">
          <span
            className="x7-pill"
            aria-hidden="true"
            style={pill ? { width: pill.w, transform: `translateX(${pill.x}px)`, opacity: 1 } : undefined}
          />
          {items.map(([id, text]) => (
            <a
              key={id}
              href={`#${id}`}
              ref={(node) => {
                links.current[id] = node
              }}
              aria-current={active === id ? 'true' : undefined}
            >
              {text}
            </a>
          ))}
        </nav>
        <button
          type="button"
          className="x7-menu"
          aria-expanded={open}
          aria-controls="x7-panel"
          onClick={() => setOpen((v) => !v)}
        >
          {label}
          <svg viewBox="0 0 12 12" width="12" height="12" aria-hidden="true">
            <path d="m2 4 4 4 4-4" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </button>
        {children}
      </div>
      <nav className="x7-panel" id="x7-panel" aria-label="Sections" hidden={!open}>
        {items.map(([id, text]) => (
          <a key={id} href={`#${id}`} aria-current={active === id ? 'true' : undefined} onClick={() => setOpen(false)}>
            {text}
          </a>
        ))}
      </nav>
    </header>
  )
}
