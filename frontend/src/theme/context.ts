import { createContext } from 'react'

export type Theme = 'dark' | 'light'

export interface ThemeValue {
  theme: Theme
  setTheme: (theme: Theme) => void
  toggleTheme: () => void
}

/**
 * Default is a no-op dark theme so components rendered in isolation
 * (unit tests, story-like previews) still get a usable value.
 */
export const ThemeContext = createContext<ThemeValue>({
  theme: 'dark',
  setTheme: () => undefined,
  toggleTheme: () => undefined,
})

export const THEME_STORAGE_KEY = 'orbit-theme'
