import { useCallback, useEffect, useRef, useState } from 'react'
import { getErrorMessage } from './api'

/**
 * Minimal data-loading hook. `key` is the dependency signature: change it to
 * refetch. The loader is kept in a ref so callers can pass inline functions
 * without triggering an infinite render loop.
 */
export function useApi<T>(loader: () => Promise<T>, key: string) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [nonce, setNonce] = useState(0)
  const loaderRef = useRef(loader)
  loaderRef.current = loader

  useEffect(() => {
    let active = true
    setLoading(true)
    setError(null)
    loaderRef
      .current()
      .then((result) => {
        if (active) setData(result)
      })
      .catch((cause: unknown) => {
        if (active) setError(getErrorMessage(cause))
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [key, nonce])

  const reload = useCallback(() => setNonce((value) => value + 1), [])

  return { data, setData, error, loading, reload }
}
