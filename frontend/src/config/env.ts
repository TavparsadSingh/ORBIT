const DEFAULT_API_BASE_URL = 'http://localhost:8080/api/v1'

function readBoolean(value: string | undefined, fallback: boolean): boolean {
  if (value === undefined || value === '') return fallback
  return value.toLowerCase() === 'true'
}

export const env = {
  apiBaseUrl: (import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE_URL).replace(/\/+$/, ''),
  useMock: readBoolean(import.meta.env.VITE_USE_MOCK, true),
} as const
