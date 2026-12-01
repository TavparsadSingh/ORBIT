import { afterEach, describe, expect, it, vi } from 'vitest'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.resetModules()
})

describe('runtime mode defaults', () => {
  it('uses the live API unless mock mode is explicitly enabled', async () => {
    vi.stubEnv('VITE_USE_MOCK', '')
    vi.resetModules()

    const { env } = await import('./env')

    expect(env.useMock).toBe(false)
  })

  it('allows an explicit mock-mode opt in for development', async () => {
    vi.stubEnv('VITE_USE_MOCK', 'true')
    vi.resetModules()

    const { env } = await import('./env')

    expect(env.useMock).toBe(true)
  })
})
