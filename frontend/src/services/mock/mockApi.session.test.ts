import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MOCK_CREDENTIALS } from './data'

/**
 * Session contract tests for the mock API: login success/invalid credentials
 * and fail-closed authentication on every other endpoint (docs/API_AND_TOOLS.md
 * §5.1, §3.4).
 *
 * Isolation: `vi.resetModules()` + dynamic import re-evaluates mockApi.ts per
 * test, resetting the module-level session and store without production-only
 * reset helpers. Fake timers advance the mock delays (200–900ms) instantly.
 */

type MockApiModule = typeof import('./mockApi')
type ApiTypesModule = typeof import('../api/types')

let mockApi: MockApiModule['mockApi']
let ApiCallError: ApiTypesModule['ApiCallError']

const MAX_DELAY = 1000

async function run<T>(promise: Promise<T>): Promise<T> {
  await vi.advanceTimersByTimeAsync(MAX_DELAY)
  return promise
}

async function expectApiError(promise: Promise<unknown>, code: string): Promise<void> {
  const assertion = expect(promise).rejects.toMatchObject({ code })
  await vi.advanceTimersByTimeAsync(MAX_DELAY)
  await assertion
}

beforeEach(async () => {
  vi.resetModules()
  vi.useFakeTimers()
  const apiModule: MockApiModule = await import('./mockApi')
  const typesModule: ApiTypesModule = await import('../api/types')
  mockApi = apiModule.mockApi
  ApiCallError = typesModule.ApiCallError
})

afterEach(() => {
  vi.useRealTimers()
})

describe('login', () => {
  it('authenticates with the documented mock credentials', async () => {
    const response = await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    expect(response.session.authenticated).toBe(true)
    expect(response.user).toEqual({ id: 'user-1', username: MOCK_CREDENTIALS.username, role: 'OPERATOR' })
  })

  it('rejects an unknown username with FORBIDDEN', async () => {
    await expectApiError(mockApi.login({ username: 'intruder', password: MOCK_CREDENTIALS.password }), 'FORBIDDEN')
  })

  it('rejects a wrong password with FORBIDDEN', async () => {
    await expectApiError(mockApi.login({ username: MOCK_CREDENTIALS.username, password: 'wrong' }), 'FORBIDDEN')
  })

  it('rejects empty credentials with FORBIDDEN', async () => {
    await expectApiError(mockApi.login({ username: '', password: '' }), 'FORBIDDEN')
  })

  it('throws ApiCallError instances carrying the documented error code', async () => {
    const promise = mockApi.login({ username: 'x', password: 'y' })
    const instanceAssertion = expect(promise).rejects.toBeInstanceOf(ApiCallError)
    const codeAssertion = expect(promise).rejects.toMatchObject({ code: 'FORBIDDEN' })
    await vi.advanceTimersByTimeAsync(MAX_DELAY)
    await instanceAssertion
    await codeAssertion
  })
})

describe('session requirements (fail closed)', () => {
  it('blocks getProjects without a session', async () => {
    await expectApiError(mockApi.getProjects(), 'FORBIDDEN')
  })

  it('blocks getServices without a session', async () => {
    await expectApiError(mockApi.getServices('project-1'), 'FORBIDDEN')
  })

  it('blocks getService without a session', async () => {
    await expectApiError(mockApi.getService('svc-orders'), 'FORBIDDEN')
  })

  it('blocks getIncidents without a session', async () => {
    await expectApiError(mockApi.getIncidents('project-1'), 'FORBIDDEN')
  })

  it('blocks getIncident without a session', async () => {
    await expectApiError(mockApi.getIncident('INC-001'), 'FORBIDDEN')
  })

  it('blocks createIncident without a session', async () => {
    await expectApiError(
      mockApi.createIncident({ projectId: 'project-1', serviceId: 'svc-orders', source: 'OPERATOR', description: 'd' }),
      'FORBIDDEN',
    )
  })

  it('blocks collectEvidence without a session', async () => {
    await expectApiError(mockApi.collectEvidence('INC-003', { serviceId: 'svc-inventory' }), 'FORBIDDEN')
  })

  it('blocks requestDiagnosis without a session', async () => {
    await expectApiError(mockApi.requestDiagnosis('INC-003'), 'FORBIDDEN')
  })

  it('blocks generateRecommendation without a session', async () => {
    await expectApiError(mockApi.generateRecommendation('INC-001'), 'FORBIDDEN')
  })

  it('blocks getAction without a session', async () => {
    await expectApiError(mockApi.getAction('action-001'), 'FORBIDDEN')
  })

  it('blocks executeAction without a session', async () => {
    await expectApiError(mockApi.executeAction('action-001'), 'FORBIDDEN')
  })

  it('blocks getPendingApprovals without a session', async () => {
    await expectApiError(mockApi.getPendingApprovals(), 'FORBIDDEN')
  })

  it('blocks approve without a session', async () => {
    await expectApiError(mockApi.approve('approval-001', {}), 'FORBIDDEN')
  })

  it('blocks reject without a session', async () => {
    await expectApiError(mockApi.reject('approval-001', {}), 'FORBIDDEN')
  })

  it('blocks verifyAction without a session', async () => {
    await expectApiError(mockApi.verifyAction('action-002'), 'FORBIDDEN')
  })

  it('blocks getIncidentAudit without a session', async () => {
    await expectApiError(mockApi.getIncidentAudit('INC-001'), 'FORBIDDEN')
  })

  it('allows reads after a successful login', async () => {
    await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    const { projects } = await run(mockApi.getProjects())
    expect(projects).toEqual([{ id: 'project-1', name: 'ORBIT Demo' }])
  })
})
