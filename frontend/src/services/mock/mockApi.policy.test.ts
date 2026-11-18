import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MOCK_CREDENTIALS } from './data'

type MockApiModule = typeof import('./mockApi')

let mockApi: MockApiModule['mockApi']
let setMockActionPolicy: MockApiModule['setMockActionPolicy']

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
  mockApi = apiModule.mockApi
  setMockActionPolicy = apiModule.setMockActionPolicy
  await run(mockApi.login({ ...MOCK_CREDENTIALS }))
})

afterEach(() => {
  vi.useRealTimers()
})

describe('Policy Guardrail (BLOCKED) Fail-Closed Boundary', () => {
  it('blocks approval when policy evaluation is BLOCKED', async () => {
    // INC-001 has action-001 and approval-001
    const inc = await run(mockApi.getIncident('INC-001'))
    expect(inc.action).not.toBeNull()
    expect(inc.approval).not.toBeNull()

    // Trigger unsafe parameter guardrail violation (e.g. replicas = 25)
    setMockActionPolicy(
      'action-001',
      'BLOCKED',
      'BLOCKED: Requested replica count (25) exceeds maximum allowable threshold (5) defined in cluster safety policy.',
    )

    const updatedInc = await run(mockApi.getIncident('INC-001'))
    expect(updatedInc.action?.policy.result).toBe('BLOCKED')

    // Approval must fail closed with ACTION_NOT_ALLOWED
    await expectApiError(mockApi.approve('approval-001', { comment: 'Try approve' }), 'ACTION_NOT_ALLOWED')
  })

  it('blocks execution when policy evaluation is BLOCKED', async () => {
    setMockActionPolicy(
      'action-001',
      'BLOCKED',
      'BLOCKED: Requested replica count (25) exceeds maximum threshold.',
    )

    await expectApiError(mockApi.executeAction('action-001'), 'ACTION_NOT_ALLOWED')
  })

  it('infers failure class from natural language descriptions when creating incidents', async () => {
    const oomInc = await run(
      mockApi.createIncident({
        projectId: 'project-1',
        serviceId: 'svc-payments',
        source: 'OPERATOR',
        description: 'payments pod hit OOMKilled memory limit after midnight batch',
      }),
    )
    const oomRecord = await run(mockApi.getIncident(oomInc.incidentId))
    expect(oomRecord.failureType).toBe('OOMKilled')

    const crashInc = await run(
      mockApi.createIncident({
        projectId: 'project-1',
        serviceId: 'svc-orders',
        source: 'OPERATOR',
        description: 'orders service is crash-looping after deploy v2.4',
      }),
    )
    const crashRecord = await run(mockApi.getIncident(crashInc.incidentId))
    expect(crashRecord.failureType).toBe('CrashLoopBackOff')
  })
})
