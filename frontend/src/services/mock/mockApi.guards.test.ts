import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MOCK_CREDENTIALS } from './data'

/**
 * Fail-closed guard tests for the mock API: evidence-before-diagnosis,
 * diagnosis-before-recommendation, approval-before-execution,
 * execution-before-verification, invalid transitions, and NOT_FOUND handling
 * (docs/API_AND_TOOLS.md §3.4 error codes, §26 taxonomy).
 *
 * Isolation: `vi.resetModules()` + dynamic import per test; fake timers.
 */

type MockApiModule = typeof import('./mockApi')

let mockApi: MockApiModule['mockApi']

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
  await run(mockApi.login({ ...MOCK_CREDENTIALS }))
})

afterEach(() => {
  vi.useRealTimers()
})

describe('NOT_FOUND for unknown resources', () => {
  it('getIncident with an unknown id', async () => {
    await expectApiError(mockApi.getIncident('INC-999'), 'NOT_FOUND')
  })

  it('getService with an unknown id', async () => {
    await expectApiError(mockApi.getService('svc-nope'), 'NOT_FOUND')
  })

  it('getAction with an unknown id', async () => {
    await expectApiError(mockApi.getAction('action-nope'), 'NOT_FOUND')
  })

  it('approve with an unknown approval id', async () => {
    await expectApiError(mockApi.approve('approval-nope', {}), 'NOT_FOUND')
  })

  it('reject with an unknown approval id', async () => {
    await expectApiError(mockApi.reject('approval-nope', {}), 'NOT_FOUND')
  })

  it('collectEvidence on an unknown incident', async () => {
    await expectApiError(mockApi.collectEvidence('INC-999', { serviceId: 'svc-orders' }), 'NOT_FOUND')
  })

  it('getIncidentAudit on an unknown incident', async () => {
    await expectApiError(mockApi.getIncidentAudit('INC-999'), 'NOT_FOUND')
  })

  it('getServices with an unknown project', async () => {
    await expectApiError(mockApi.getServices('project-nope'), 'NOT_FOUND')
  })
})

describe('createIncident validation', () => {
  it('rejects a source other than OPERATOR or MONITORING', async () => {
    await expectApiError(
      mockApi.createIncident({ projectId: 'project-1', serviceId: 'svc-orders', source: 'CRON' as 'OPERATOR', description: 'd' }),
      'INVALID_REQUEST',
    )
  })

  it('rejects an empty description', async () => {
    await expectApiError(
      mockApi.createIncident({ projectId: 'project-1', serviceId: 'svc-orders', source: 'OPERATOR', description: '   ' }),
      'INVALID_REQUEST',
    )
  })

  it('rejects an unknown service', async () => {
    await expectApiError(
      mockApi.createIncident({ projectId: 'project-1', serviceId: 'svc-nope', source: 'OPERATOR', description: 'd' }),
      'NOT_FOUND',
    )
  })

  it('rejects an unknown project', async () => {
    await expectApiError(
      mockApi.createIncident({ projectId: 'project-nope', serviceId: 'svc-orders', source: 'OPERATOR', description: 'd' }),
      'NOT_FOUND',
    )
  })
})

describe('ordering guards (fail closed)', () => {
  it('evidence-before-diagnosis: requestDiagnosis without evidence', async () => {
    await expectApiError(mockApi.requestDiagnosis('INC-003'), 'INVALID_REQUEST')
  })

  it('diagnosis-before-recommendation: generateRecommendation without diagnosis', async () => {
    await expectApiError(mockApi.generateRecommendation('INC-003'), 'INVALID_REQUEST')
  })

  it('approval-before-execution: executeAction on a PENDING_APPROVAL action', async () => {
    await expectApiError(mockApi.executeAction('action-001'), 'APPROVAL_REQUIRED')
  })

  it('execution-before-verification: verifyAction on a PENDING_APPROVAL action', async () => {
    await expectApiError(mockApi.verifyAction('action-001'), 'INVALID_REQUEST')
  })

  it('execution-before-verification: verifyAction on a VERIFIED action', async () => {
    await expectApiError(mockApi.verifyAction('action-002'), 'INVALID_REQUEST')
  })

  it('collectEvidence rejects a serviceId that does not match the incident', async () => {
    await expectApiError(mockApi.collectEvidence('INC-003', { serviceId: 'svc-orders' }), 'INVALID_REQUEST')
  })
})

describe('invalid workflow transitions', () => {
  it('rejects a second diagnosis while the incident is not in a failed terminal state', async () => {
    await expectApiError(mockApi.requestDiagnosis('INC-001'), 'INVALID_REQUEST')
  })

  it('rejects a recommendation when the incident already has an action', async () => {
    await expectApiError(mockApi.generateRecommendation('INC-001'), 'INVALID_REQUEST')
  })

  it('rejects approve when the approval is already APPROVED', async () => {
    await expectApiError(mockApi.approve('approval-002', {}), 'INVALID_REQUEST')
  })

  it('rejects reject when the approval is already APPROVED', async () => {
    await expectApiError(mockApi.reject('approval-002', {}), 'INVALID_REQUEST')
  })

  it('rejects approve when the approval is already REJECTED', async () => {
    await run(mockApi.reject('approval-001', { comment: 'rejected first' }))
    await expectApiError(mockApi.approve('approval-001', {}), 'INVALID_REQUEST')
  })

  it('still blocks execution after rejection (approval state enforced)', async () => {
    await run(mockApi.reject('approval-001', { comment: 'no' }))
    await expectApiError(mockApi.executeAction('action-001'), 'APPROVAL_REQUIRED')
  })
})

/**
 * Coverage gaps — policy branches that exist in mockApi.ts but cannot be
 * reached through the public interface with the current mock data/templates.
 * Documented here instead of altering production code to make them testable:
 *
 * - ACTION_NOT_ALLOWED (type not on allow-list): `buildPolicy` + recommendation
 *   templates in data.ts only ever emit RESTART/ROLLBACK/SCALE, and actions are
 *   created exclusively through generateRecommendation — no public path creates
 *   a non-allow-listed action type.
 * - ACTION_NOT_ALLOWED (policy BLOCKED): `buildPolicy` always returns
 *   result 'PASSED'; no template or endpoint produces a BLOCKED evaluation.
 * - EXECUTION_FAILED: executeAction always simulates success.
 * - Verification INCONCLUSIVE: seeded/created incidents only carry
 *   expectedVerificationOutcome 'SUCCESS' (new) or 'FAILED' (INC-004); the
 *   mock has no public setter for 'INCONCLUSIVE'.
 * - Policy result 'PENDING': never produced by the mock.
 */
