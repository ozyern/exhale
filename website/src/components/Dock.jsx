import { useEffect, useRef, useState } from 'react'
import { ExploreIcon, HomeIcon, LibraryIcon, RadioIcon, SearchIcon } from '../icons.jsx'

export const DOCK_TABS = [
  { label: 'Home', Icon: HomeIcon },
  { label: 'Radio', Icon: RadioIcon },
  { label: 'Library', Icon: LibraryIcon },
  { label: 'Explore', Icon: ExploreIcon },
  { label: 'Search', Icon: SearchIcon },
]

/**
 * The dock, rebuilt for the browser.
 *
 * Same construction as Exhale 1.0.601's `LiquidTabBar`: five equal-width
 * slots inside one translucent glass pill, with a luminous lens capsule that
 * stretches and glides across tabs on drag or tap.
 */
export default function Dock({
  active,
  onSelect,
  compact = false,
  withSearch = false,
}) {
  const [stretching, setStretching] = useState(false)
  const [dragPos, setDragPos] = useState(null)
  const timer = useRef(0)
  const dockRef = useRef(null)
  const dragStart = useRef(null)

  useEffect(() => () => window.clearTimeout(timer.current), [])

  const select = (index) => {
    if (index !== active) {
      setStretching(true)
      window.clearTimeout(timer.current)
      timer.current = window.setTimeout(() => setStretching(false), 340)
    }
    onSelect(index)
  }

  const handlePointerDown = (e) => {
    const dock = dockRef.current
    if (!dock) return
    const rect = dock.getBoundingClientRect()
    dragStart.current = {
      startX: e.clientX,
      startActive: active,
      slotWidth: (rect.width - 8) / DOCK_TABS.length,
      moved: false,
      captured: false,
      pointerId: e.pointerId,
    }
  }

  const handlePointerMove = (e) => {
    if (!dragStart.current) return
    const { startX, startActive, slotWidth, captured, pointerId } = dragStart.current
    const deltaX = e.clientX - startX
    if (Math.abs(deltaX) > 4) {
      dragStart.current.moved = true
      if (!captured) {
        dragStart.current.captured = true
        e.currentTarget.setPointerCapture?.(pointerId)
      }
      const rawPos = startActive + deltaX / slotWidth
      let clampedPos = rawPos
      if (rawPos < 0) {
        clampedPos = rawPos * 0.35
      } else if (rawPos > DOCK_TABS.length - 1) {
        clampedPos = (DOCK_TABS.length - 1) + (rawPos - (DOCK_TABS.length - 1)) * 0.35
      }
      setDragPos(clampedPos)
    }
  }

  const handlePointerUp = () => {
    if (!dragStart.current) return
    const { moved } = dragStart.current
    if (moved && dragPos !== null) {
      const nearest = Math.max(0, Math.min(DOCK_TABS.length - 1, Math.round(dragPos)))
      select(nearest)
    }
    dragStart.current = null
    setDragPos(null)
  }

  const isDragging = dragPos !== null
  const currentPos = isDragging ? dragPos : active
  const slot = `calc((100% - 8px) / ${DOCK_TABS.length})`

  return (
    <div className="dock-row">
      <div
        className="dock glass"
        ref={dockRef}
        role="tablist"
        aria-label="Exhale navigation"
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerUp}
        style={{
          cursor: isDragging ? 'grabbing' : 'grab',
          touchAction: 'none',
          userSelect: 'none',
        }}
      >
        <span
          className="dock-capsule"
          aria-hidden="true"
          style={{
            width: slot,
            transform: `translateX(calc(${currentPos} * 100%)) scaleX(${
              isDragging ? 1.1 : stretching ? 1.14 : 1
            }) scaleY(${isDragging ? 0.92 : stretching ? 0.93 : 1})`,
            transition: isDragging
              ? 'none'
              : 'transform 0.52s cubic-bezier(0.18, 1, 0.22, 1), width 0.52s cubic-bezier(0.18, 1, 0.22, 1)',
          }}
        />
        {DOCK_TABS.map((tab, index) => {
          const on = isDragging ? Math.round(dragPos) === index : index === active
          return (
            <button
              key={tab.label}
              type="button"
              role="tab"
              aria-selected={on}
              data-on={on}
              className="dock-tab"
              onClick={() => {
                if (!dragStart.current?.moved) select(index)
              }}
            >
              <tab.Icon filled={on} />
              <span>{compact ? tab.short ?? tab.label : tab.label}</span>
            </button>
          )
        })}
      </div>

      {withSearch && (
        <button
          type="button"
          className="dock-circle glass"
          aria-label="Search"
          onClick={() => onSelect(DOCK_TABS.length - 1)}
        >
          <SearchIcon />
        </button>
      )}
    </div>
  )
}
