import { useEffect, useRef, useState } from 'react'

/**
 * Smooth IntersectionObserver hook for scroll-triggered reveal animations.
 * Once an element enters or has already passed above the viewport, it stays
 * permanently visible so scrolling back up never hides content.
 */
export function useInView<T extends HTMLElement = HTMLDivElement>(
  options: { threshold?: number; rootMargin?: string } = {},
) {
  const ref = useRef<T>(null)
  const [inView, setInView] = useState(() => typeof IntersectionObserver === 'undefined')
  const { threshold = 0.04, rootMargin = '0px 0px -10px 0px' } = options

  useEffect(() => {
    const el = ref.current
    if (!el || typeof IntersectionObserver === 'undefined') return

    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting || entry.boundingClientRect.top < 0) {
          setInView(true)
          observer.unobserve(el)
        }
      },
      { threshold, rootMargin },
    )

    observer.observe(el)
    return () => observer.disconnect()
  }, [threshold, rootMargin])

  return { ref, inView }
}
