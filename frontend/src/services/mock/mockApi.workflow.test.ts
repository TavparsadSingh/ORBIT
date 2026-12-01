import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MOCK_CREDENTIALS } from './data'

/**
 * End-to-end workflow tests against the mock API: the documented closed loop
 * (evidence → diagnosis → recommendation → approval → execution → fresh
 * verification), chronological audit records, rejection, and re-diagnosis of a
 * failed incident (docs/API_AND_TOOLS.md §8–§15).
 *
 * Isolation: `vi.resetModules()` + dynamic import per test resets the
 * module-level store/session; fake timers advance the 200–900ms mock delays.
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

describe('successful closed-loop workflow', () => {
  it('runs create → evidence → diagnosis → recommendation → approval → execute → verify SUCCESS with a complete audit trail', async () => {
    const created = await run(
      mockApi.createIncident({ projectId: 'project-1', serviceId: 'svc-payments', source: 'OPERATOR', description: 'Checkout failing after deploy' }),
    )
    expect(created).toEqual({ incidentId: 'INC-005', status: 'INVESTIGATING' })

    const evidence = await run(mockApi.collectEvidence(created.incidentId, { serviceId: 'svc-payments' }))
    expect(evidence.incidentId).toBe(created.incidentId)
    expect(evidence.evidence.kubernetes.pods.length).toBeGreaterThan(0)
    expect(evidence.evidence.metrics.summary.length).toBeGreaterThan(0)

    const diagnosis = await run(mockApi.requestDiagnosis(created.incidentId))
    expect(diagnosis.incidentId).toBe(created.incidentId)
    expect(diagnosis.status).toBe('COMPLETED')
    expect(diagnosis.diagnosis.category).toBe('SERVICE_DEGRADATION')
    expect(diagnosis.diagnosis.evidenceReferences.length).toBeGreaterThan(0)

    const recommendation = await run(mockApi.generateRecommendation(created.incidentId))
    expect(recommendation.action.type).toBe('RESTART')
    expect(recommendation.action.riskLevel).toBe('MEDIUM')
    expect(recommendation.action.approvalRequired).toBe(true)

    const pending = await run(mockApi.getPendingApprovals())
    const approval = pending.approvals.find((entry) => entry.incidentId === created.incidentId)
    expect(approval).toBeDefined()
    expect(approval?.status).toBe('PENDING')

    const approved = await run(mockApi.approve(approval!.id, { comment: 'Reviewed evidence; proceed.' }))
    expect(approved.status).toBe('APPROVED')
    expect(approved.decidedBy).toBe(MOCK_CREDENTIALS.username)
    expect(approved.comment).toBe('Reviewed evidence; proceed.')

    const executed = await run(mockApi.executeAction(recommendation.actionId))
    expect(executed.state).toBe('EXECUTED')

    const verification = await run(mockApi.verifyAction(recommendation.actionId))
    expect(verification.status).toBe('SUCCESS')
    expect(verification.checks).toEqual({
      kubernetesHealth: 'HEALTHY',
      deploymentState: 'AVAILABLE',
      applicationHealth: 'HEALTHY',
      relevantMetrics: 'STABLE',
    })

    const incident = await run(mockApi.getIncident(created.incidentId))
    expect(incident.status).toBe('RESOLVED')
    expect(incident.outcome).toBe('Recovery verified — service returned to healthy state.')

    const audit = await run(mockApi.getIncidentAudit(created.incidentId))
    expect(audit.events.map((event) => event.label)).toEqual([
      'Incident Created',
      'Evidence Collected',
      'Diagnosis Created',
      'Recommendation Created',
      'Policy Evaluated',
      'Approval Requested',
      'Approval Granted',
      'Action Started',
      'Action Executed',
      'Verification Started',
      'Verification Completed',
      'Recovery Verified',
    ])
    for (const event of audit.events) {
      expect(event.id).toBeTruthy()
      expect(event.timestamp).toBeTruthy()
    }
  })

  it('heals the target service after a verified recovery', async () => {
    const before = await run(mockApi.getService('svc-payments'))
    expect(before.status).toBe('DEGRADED')

    const created = await run(
      mockApi.createIncident({ projectId: 'project-1', serviceId: 'svc-payments', source: 'MONITORING', description: 'Degraded payments' }),
    )
    await run(mockApi.collectEvidence(created.incidentId, { serviceId: 'svc-payments' }))
    await run(mockApi.requestDiagnosis(created.incidentId))
    const recommendation = await run(mockApi.generateRecommendation(created.incidentId))
    const pending = await run(mockApi.getPendingApprovals())
    const approval = pending.approvals.find((entry) => entry.incidentId === created.incidentId)
    await run(mockApi.approve(approval!.id, {}))
    await run(mockApi.executeAction(recommendation.actionId))
    await run(mockApi.verifyAction(recommendation.actionId))

    const after = await run(mockApi.getService('svc-payments'))
    expect(after.status).toBe('HEALTHY')
    expect(after.health?.restartsLastHour).toBe(0)
  })
})

describe('approval rejection', () => {
  it('stops the workflow before execution and records the rejection in the audit', async () => {
    const rejected = await run(mockApi.reject('approval-001', { comment: 'Change window closed.' }))
    expect(rejected.status).toBe('REJECTED')
    expect(rejected.decidedBy).toBe(MOCK_CREDENTIALS.username)
    expect(rejected.comment).toBe('Change window closed.')

    const incident = await run(mockApi.getIncident('INC-001'))
    expect(incident.status).toBe('REJECTED')
    expect(incident.action?.state).toBe('REJECTED')
    expect(incident.outcome).toBe('Action rejected by the operator — workflow stopped before execution.')

    const audit = await run(mockApi.getIncidentAudit('INC-001'))
    expect(audit.events.at(-1)).toMatchObject({ label: 'Approval Rejected', detail: expect.stringContaining('Rejected by') })
  })

  it('keeps execution blocked after rejection', async () => {
    await run(mockApi.reject('approval-001', {}))
    await expectApiError(mockApi.executeAction('action-001'), 'APPROVAL_REQUIRED')
  })

  it('removes the approval from the pending list', async () => {
    const before = await run(mockApi.getPendingApprovals())
    expect(before.approvals.some((entry) => entry.id === 'approval-001')).toBe(true)

    await run(mockApi.reject('approval-001', {}))

    const after = await run(mockApi.getPendingApprovals())
    expect(after.approvals.some((entry) => entry.id === 'approval-001')).toBe(false)
  })
})

describe('re-diagnosis after a failed verification', () => {
  it('clears the failed workflow, issues a new diagnosis, and records Re-diagnosis Completed', async () => {
    const diagnosis = await run(mockApi.requestDiagnosis('INC-004'))
    expect(diagnosis.incidentId).toBe('INC-004')
    expect(diagnosis.diagnosis.category).toBe('OOM_KILLED')

    const incident = await run(mockApi.getIncident('INC-004'))
    expect(incident.status).toBe('DIAGNOSED')
    expect(incident.action).toBeNull()
    expect(incident.approval).toBeNull()
    expect(incident.verification).toBeNull()

    const audit = await run(mockApi.getIncidentAudit('INC-004'))
    expect(audit.events.at(-1)).toMatchObject({ label: 'Re-diagnosis Completed', detail: expect.stringContaining('previous action cleared') })
  })

  it('supports a second recommendation → approval → execution → FAILED verification loop on the same incident', async () => {
    await run(mockApi.requestDiagnosis('INC-004'))
    const recommendation = await run(mockApi.generateRecommendation('INC-004'))
    expect(recommendation.action.type).toBe('ROLLBACK')
    expect(recommendation.action.riskLevel).toBe('HIGH')

    const pending = await run(mockApi.getPendingApprovals())
    const approval = pending.approvals.find((entry) => entry.incidentId === 'INC-004')
    expect(approval?.status).toBe('PENDING')

    await run(mockApi.approve(approval!.id, {}))
    const executed = await run(mockApi.executeAction(recommendation.actionId))
    expect(executed.state).toBe('EXECUTED')

    const verification = await run(mockApi.verifyAction(recommendation.actionId))
    expect(verification.status).toBe('FAILED')
    expect(verification.checks.applicationHealth).toBe('DEGRADED')
    expect(verification.checks.relevantMetrics).toBe('CRITICAL')

    const incident = await run(mockApi.getIncident('INC-004'))
    expect(incident.status).toBe('FAILED')

    const audit = await run(mockApi.getIncidentAudit('INC-004'))
    expect(audit.events.at(-1)).toMatchObject({ label: 'Verification Completed', detail: expect.stringContaining('FAILED') })
  })
})

describe('getPendingApprovals', () => {
  it('lists only PENDING approvals in chronological order', async () => {
    const { approvals } = await run(mockApi.getPendingApprovals())
    expect(approvals.map((entry) => entry.id)).toEqual(['approval-001'])
    expect(approvals.every((entry) => entry.status === 'PENDING')).toBe(true)
    expect(approvals[0].requestedAt <= approvals[approvals.length - 1].requestedAt).toBe(true)
  })
})
