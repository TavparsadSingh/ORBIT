// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MOCK_CREDENTIALS } from './data'

type MockApiModule = typeof import('./mockApi')

let mockApi: MockApiModule['mockApi']
let resetDemoState: MockApiModule['resetDemoState']
let getStoredUser: MockApiModule['getStoredUser']

const MAX_DELAY = 1000

async function run<T>(promise: Promise<T>): Promise<T> {
  await vi.advanceTimersByTimeAsync(MAX_DELAY)
  return promise
}

beforeEach(async () => {
  window.sessionStorage.clear()
  vi.resetModules()
  vi.useFakeTimers()
  const mod: MockApiModule = await import('./mockApi')
  mockApi = mod.mockApi
  resetDemoState = mod.resetDemoState
  getStoredUser = mod.getStoredUser
})

afterEach(() => {
  vi.useRealTimers()
  window.sessionStorage.clear()
})

describe('sessionStorage persistence and resetDemoState', () => {
  it('persists sessionUser in sessionStorage on login', async () => {
    expect(window.sessionStorage.getItem('orbit_demo_user_v1')).toBeNull()
    const response = await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    expect(response.session.authenticated).toBe(true)

    const storedUserJson = window.sessionStorage.getItem('orbit_demo_user_v1')
    expect(storedUserJson).not.toBeNull()
    const storedUser = JSON.parse(storedUserJson!)
    expect(storedUser.username).toBe('operator')
    expect(getStoredUser()?.username).toBe('operator')
  })

  it('persists incident mutations into sessionStorage', async () => {
    await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    const created = await run(
      mockApi.createIncident({
        projectId: 'project-1',
        serviceId: 'svc-orders',
        source: 'OPERATOR',
        description: 'Orders crash-looping test',
      }),
    )
    expect(created.incidentId).toBe('INC-005')

    const rawStore = window.sessionStorage.getItem('orbit_demo_store_v1')
    expect(rawStore).not.toBeNull()
    const parsedStore = JSON.parse(rawStore!)
    expect(parsedStore.incidents.some((inc: { id: string }) => inc.id === 'INC-005')).toBe(true)
  })

  it('restores clean seed state when resetDemoState is invoked', async () => {
    await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    await run(
      mockApi.createIncident({
        projectId: 'project-1',
        serviceId: 'svc-orders',
        source: 'OPERATOR',
        description: 'Temporary incident',
      }),
    )

    // Reset demo
    resetDemoState()

    const rawStore = window.sessionStorage.getItem('orbit_demo_store_v1')
    const parsedStore = JSON.parse(rawStore!)
    expect(parsedStore.incidents.map((i: { id: string }) => i.id)).toEqual(['INC-001', 'INC-002', 'INC-003', 'INC-004'])
  })
})
