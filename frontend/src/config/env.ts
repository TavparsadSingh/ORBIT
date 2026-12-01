const DEFAULT_API_BASE_URL = 'http://localhost:8080/api/v1'

function readBoolean(value: string | undefined, fallback: boolean): boolean {
  if (value === undefined || value === '') return fallback
  return value.toLowerCase() === 'true'
}

/** Keeps both absolute URLs and same-origin relative paths (e.g. `/api/v1`). */
function normalizeApiBaseUrl(value: string | undefined): string {
  const baseUrl = (value ?? '').trim() || DEFAULT_API_BASE_URL
  return baseUrl.replace(/\/+$/, '')
}

export const env = {
  apiBaseUrl: normalizeApiBaseUrl(import.meta.env.VITE_API_BASE_URL),
  useMock: readBoolean(import.meta.env.VITE_USE_MOCK, false),
} as const
