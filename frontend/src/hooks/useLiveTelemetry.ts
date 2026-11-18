import { useCallback, useEffect, useRef, useState } from 'react'

export interface LiveTelemetry {
  live: boolean
  setLive: (live: boolean) => void
  toggle: () => void
}

/**
 * Polls an operation every `intervalMs` while live-sync is active.
 * Ticks never overlap and stop when the browser tab is hidden.
 */
export function useLiveTelemetry(tick: () => void | Promise<void>, intervalMs = 3000): LiveTelemetry {
  const [live, setLive] = useState(true)
  const tickRef = useRef(tick)
  const runningRef = useRef(false)

  useEffect(() => {
    tickRef.current = tick
  })

  useEffect(() => {
    if (!live) return
    let cancelled = false

    const run = async () => {
      if (cancelled || runningRef.current) return
      if (typeof document !== 'undefined' && document.hidden) return
      runningRef.current = true
      try {
        await tickRef.current()
      } catch {
        // Transient polling failures must never break the operator console.
      } finally {
        runningRef.current = false
      }
    }

    const timer = window.setInterval(() => {
      void run()
    }, intervalMs)

    return () => {
      cancelled = true
      window.clearInterval(timer)
    }
  }, [live, intervalMs])

  const toggle = useCallback(() => setLive((current) => !current), [])

  return { live, setLive, toggle }
}
