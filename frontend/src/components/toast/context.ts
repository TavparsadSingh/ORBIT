import { createContext } from 'react'

export type ToastTone = 'success' | 'error' | 'warning' | 'info'

export interface ToastInput {
  id?: string
  title: string
  message?: string
  durationMs?: number
}

export interface ToastApi {
  success: (input: ToastInput | string) => void
  error: (input: ToastInput | string) => void
  warning: (input: ToastInput | string) => void
  info: (input: ToastInput | string) => void
  dismiss: (id: string) => void
}

const NOOP_TOAST: ToastApi = {
  success: () => {},
  error: () => {},
  warning: () => {},
  info: () => {},
  dismiss: () => {},
}

export const ToastContext = createContext<ToastApi>(NOOP_TOAST)
