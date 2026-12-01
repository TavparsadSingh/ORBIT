import { useContext } from 'react'
import { ToastContext, type ToastApi } from './context'

/**
 * Returns the global toast notification API.
 * Safe to call outside `<ToastProvider>` (returns a no-op fallback in unit tests).
 */
export function useToast(): ToastApi {
  return useContext(ToastContext)
}
