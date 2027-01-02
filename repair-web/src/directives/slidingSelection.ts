import type { Directive } from 'vue'

type SelectionKind = 'segments' | 'nav' | 'orders'
type Bounds = { x: number; y: number; width: number; height: number }

const cleanup = new WeakMap<HTMLElement, () => void>()

/** A single measured selection surface; controls remain the source of truth. */
export const slidingSelection: Directive<HTMLElement, SelectionKind | undefined> = {
  mounted(container, binding) {
    const kind = binding.value ?? 'segments'
    const candidates =
      kind === 'nav' ? '.admin-nav-item, .admin-nav-group-body' : 'button[aria-pressed], button[aria-selected]'
    const selected =
      kind === 'nav'
        ? '.admin-nav-item[aria-current]:not([aria-current="false"])'
        : 'button[aria-pressed="true"], button[aria-selected="true"]'
    container.dataset.slidingSelection = kind

    let previous: HTMLElement | null = null
    let bounds: Bounds | null = null
    let frame = 0
    let destroyed = false
    const tracked = new Set<HTMLElement>()
    const sync = () => {
      frame = 0
      if (destroyed) return
      const target = container.querySelector<HTMLElement>(selected)
      const outer = container.getBoundingClientRect()
      const rect = target?.getBoundingClientRect()
      if (
        !target ||
        !rect ||
        !rect.width ||
        !rect.height ||
        !outer.width ||
        !outer.height ||
        (kind === 'nav' && target.closest('.admin-nav-group-body[data-open="false"]'))
      ) {
        delete container.dataset.slidingReady
        delete container.dataset.slidingAnimate
        previous = null
        bounds = null
        return
      }
      const next = {
        x: rect.left - outer.left + container.scrollLeft - container.clientLeft,
        y: rect.top - outer.top + container.scrollTop - container.clientTop,
        width: rect.width,
        height: rect.height,
      }
      const unchanged =
        bounds !== null &&
        (Object.keys(next) as (keyof Bounds)[]).every((key) => Math.abs(next[key] - bounds![key]) < 0.25)
      // A resize or scroll with the same selected control must not restart the slide.
      if (target === previous && unchanged) return
      container.dataset.slidingAnimate = String(previous !== null && target !== previous)
      for (const key of Object.keys(next) as (keyof Bounds)[]) {
        container.style.setProperty('--bx-selection-' + key, next[key] + 'px')
      }
      container.dataset.slidingReady = 'true'
      previous = target
      bounds = next
    }
    const schedule = () => {
      if (!frame && !destroyed) frame = requestAnimationFrame(sync)
    }
    const resize = new ResizeObserver(schedule)
    resize.observe(container)
    const watchChildren = () => {
      const children = new Set(container.querySelectorAll<HTMLElement>(candidates))
      for (const child of tracked) {
        if (!children.has(child)) {
          resize.unobserve(child)
          tracked.delete(child)
        }
      }
      for (const child of children) {
        if (!tracked.has(child)) {
          tracked.add(child)
          resize.observe(child)
        }
      }
    }
    const observer = new MutationObserver((records) => {
      if (records.some((record) => record.type === 'childList')) watchChildren()
      schedule()
    })
    watchChildren()
    observer.observe(container, {
      subtree: true,
      childList: true,
      attributes: true,
      attributeFilter: ['aria-current', 'aria-pressed', 'aria-selected', 'class', 'hidden', 'data-open'],
    })
    // Initial placement is immediate, not a flight from the top-left.
    sync()
    cleanup.set(container, () => {
      destroyed = true
      observer.disconnect()
      resize.disconnect()
      if (frame) cancelAnimationFrame(frame)
      cleanup.delete(container)
    })
  },
  unmounted(container) {
    cleanup.get(container)?.()
  },
}
