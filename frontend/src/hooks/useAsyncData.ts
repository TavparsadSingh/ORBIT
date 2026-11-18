import { useCallback, useEffect, useRef, useState } from 'react'

export interface AsyncResource<T> {
  data: T | null
  error: Error | null
  loading: boolean
  reload: () => void
}

/**
 * Loads an API resource with explicit loading / success / error states
 * (UI §20) plus a manual reload used after every workflow operation.
 *
 * `key` identifies the resource (route id, screen name): changing it resets
 * the visible state and triggers a fresh load. The previous data is kept
 * while reloading, so sections update in place without flashing. The loader
 * itself lives in a ref, so callers may pass inline closures safely.
 */
export function useAsyncData<T>(loader: () => Promise<T>, key: string): AsyncResource<T> {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<Error | null>(null)
  const [loading, setLoading] = useState(true)
  const [version, setVersion] = useState(0)
  const loaderRef = useRef(loader)

  useEffect(() => {
    loaderRef.current = loader
  })

  const [lastKey, setLastKey] = useState(key)
  if (lastKey !== key) {
    setLastKey(key)
    setData(null)
    setError(null)
    setLoading(true)
  }

  useEffect(() => {
    const handleReset = () => {
      setVersion((v) => v + 1)
    }
    if (typeof window !== 'undefined') {
      window.addEventListener('orbit:demo-reset', handleReset)
      return () => {
        window.removeEventListener('orbit:demo-reset', handleReset)
      }
    }
  }, [])

  useEffect(() => {
    let cancelled = false
    loaderRef.current().then(
      (value) => {
        if (!cancelled) {
          setData(value)
          setError(null)
          setLoading(false)
        }
      },
      (reason: unknown) => {
        if (!cancelled) {
          setData(null)
          setError(reason instanceof Error ? reason : new Error(String(reason)))
          setLoading(false)
        }
      },
    )
    return () => {
      cancelled = true
    }
  }, [key, version])

  const reload = useCallback(() => {
    setLoading(true)
    setError(null)
    setVersion((value) => value + 1)
  }, [])

  return { data, error, loading, reload }
}
