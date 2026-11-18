import { describe, expect, it } from 'vitest'
import type {
  Action,
  Approval,
  Diagnosis,
  EvidenceBundle,
  Incident,
  IncidentState,
  Verification,
} from '../services/api/types'
import { actionLabel, currentStageName, isTerminal, TERMINAL_STATES, verificationLabel, workflowStages } from './workflow'

function makeEvidence(): EvidenceBundle {
  return {
    kubernetes: { pods: [{ name: 'p-1', phase: 'Running', ready: '1/1', restarts: 0 }] },
    events: [],
    logs: [],
    metrics: { summary: [] },
    deployment: {
      name: 'svc',
      image: 'img:1',
      revision: 1,
      previousRevision: null,
      replicas: 1,
      availableReplicas: 1,
      updatedAt: '2026-10-07T09:00:00Z',
    },
  }
}

function makeDiagnosis(): Diagnosis {
  return {
    diagnosisId: 'diag-1',
    incidentId: 'INC-TEST',
    status: 'COMPLETED',
    diagnosis: { category: 'CRASH_LOOP', summary: 's', confidence: 0.9, evidenceReferences: [], explanation: 'e' },
  }
}

function makeAction(state: Action['state']): Action {
  const base: Action = {
    id: 'action-1',
    incidentId: 'INC-TEST',
    type: 'RESTART',
    targetServiceId: 'svc-test',
    riskLevel: 'MEDIUM',
    approvalRequired: true,
    reason: 'r',
    state,
    policy: { result: 'PASSED', approvalRequired: true, reason: 'p' },
    expectedVerification: 'ev',
    createdAt: '2026-10-07T09:00:00Z',
    updatedAt: '2026-10-07T09:00:00Z',
  }
  return base
}

function makeApproval(status: Approval['status']): Approval {
  return { id: 'approval-1', actionId: 'action-1', incidentId: 'INC-TEST', status, requestedAt: '2026-10-07T09:00:00Z' }
}

function makeVerification(status: Verification['status']): Verification {
  return {
    verificationId: 'verify-1',
    actionId: 'action-1',
    status,
    checks: { kubernetesHealth: 'HEALTHY', deploymentState: 'AVAILABLE', applicationHealth: 'OK', relevantMetrics: 'STABLE' },
    startedAt: '2026-10-07T09:00:00Z',
    completedAt: '2026-10-07T09:01:00Z',
  }
}

function makeIncident(overrides: Partial<Incident>): Incident {
  return {
    id: 'INC-TEST',
    serviceId: 'svc-test',
    serviceName: 'test',
    namespace: 'orbit-demo',
    failureType: 'Under Investigation',
    source: 'OPERATOR',
    status: 'INVESTIGATING',
    createdAt: '2026-10-07T09:00:00Z',
    description: 'd',
    evidence: null,
    diagnosis: null,
    action: null,
    approval: null,
    verification: null,
    ...overrides,
  }
}

describe('isTerminal', () => {
  it('treats every documented terminal state as terminal', () => {
    for (const state of TERMINAL_STATES) {
      expect(isTerminal(state)).toBe(true)
    }
  })

  it('treats in-flight states as non-terminal', () => {
    const inFlight: IncidentState[] = ['INVESTIGATING', 'DIAGNOSED', 'RECOMMENDED', 'PENDING_APPROVAL', 'APPROVED', 'EXECUTING', 'EXECUTED', 'VERIFYING']
    for (const state of inFlight) {
      expect(isTerminal(state)).toBe(false)
    }
  })
})

describe('workflowStages', () => {
  it('marks Evidence as the current stage on a fresh incident', () => {
    const stages = workflowStages(makeIncident({}))
    expect(stages.map((stage) => [stage.key, stage.tone, stage.current])).toEqual([
      ['evidence', 'info', true],
      ['diagnosis', 'neutral', false],
      ['recommendation', 'neutral', false],
      ['approval', 'neutral', false],
      ['execution', 'neutral', false],
      ['verification', 'neutral', false],
    ])
  })

  it('advances the current stage after evidence is collected', () => {
    const stages = workflowStages(makeIncident({ evidence: makeEvidence(), status: 'DIAGNOSED' }))
    expect(stages[0]).toMatchObject({ key: 'evidence', tone: 'ok', current: false })
    expect(stages[1]).toMatchObject({ key: 'diagnosis', tone: 'info', current: true })
  })

  it('keeps Policy / Approval current while the approval is pending', () => {
    const stages = workflowStages(
      makeIncident({
        evidence: makeEvidence(),
        diagnosis: makeDiagnosis(),
        action: makeAction('PENDING_APPROVAL'),
        approval: makeApproval('PENDING'),
        status: 'PENDING_APPROVAL',
      }),
    )
    expect(stages[2]).toMatchObject({ key: 'recommendation', tone: 'ok', current: false })
    expect(stages[3]).toMatchObject({ key: 'approval', tone: 'info', current: true })
  })

  it('marks every stage done with no current stage after verified success', () => {
    const stages = workflowStages(
      makeIncident({
        evidence: makeEvidence(),
        diagnosis: makeDiagnosis(),
        action: makeAction('VERIFIED'),
        approval: makeApproval('APPROVED'),
        verification: makeVerification('SUCCESS'),
        status: 'RESOLVED',
      }),
    )
    expect(stages.every((stage) => !stage.current)).toBe(true)
    expect(stages.every((stage) => stage.tone === 'ok')).toBe(true)
  })

  it('flags the approval stage danger on rejection and makes Execution current', () => {
    const stages = workflowStages(
      makeIncident({
        evidence: makeEvidence(),
        diagnosis: makeDiagnosis(),
        action: makeAction('REJECTED'),
        approval: makeApproval('REJECTED'),
        status: 'REJECTED',
      }),
    )
    expect(stages[3]).toMatchObject({ key: 'approval', tone: 'danger', current: false })
    expect(stages[4]).toMatchObject({ key: 'execution', tone: 'info', current: true })
  })

  it('flags Verification danger on a FAILED verification result', () => {
    const stages = workflowStages(
      makeIncident({
        evidence: makeEvidence(),
        diagnosis: makeDiagnosis(),
        action: makeAction('EXECUTED'),
        approval: makeApproval('APPROVED'),
        verification: makeVerification('FAILED'),
        status: 'FAILED',
      }),
    )
    expect(stages[5]).toMatchObject({ key: 'verification', tone: 'danger', current: false })
  })

  it('warns on Verification when the result is INCONCLUSIVE', () => {
    const stages = workflowStages(
      makeIncident({
        evidence: makeEvidence(),
        diagnosis: makeDiagnosis(),
        action: makeAction('EXECUTED'),
        approval: makeApproval('APPROVED'),
        verification: makeVerification('INCONCLUSIVE'),
        status: 'INCONCLUSIVE',
      }),
    )
    expect(stages[5]).toMatchObject({ key: 'verification', tone: 'warn', current: false })
  })
})

describe('currentStageName', () => {
  it('returns the documented stage name for every incident state', () => {
    const expected: Record<IncidentState, string> = {
      INVESTIGATING: 'Evidence',
      DIAGNOSED: 'Diagnosis',
      RECOMMENDED: 'Recommendation',
      PENDING_APPROVAL: 'Policy / Approval',
      APPROVED: 'Execution',
      EXECUTING: 'Execution',
      EXECUTED: 'Execution',
      VERIFYING: 'Verification',
      RESOLVED: 'Complete — recovery verified',
      SUCCESS: 'Complete — recovery verified',
      FAILED: 'Recovery failed',
      INCONCLUSIVE: 'Verification inconclusive',
      REJECTED: 'Stopped — action rejected',
    }
    for (const [state, label] of Object.entries(expected)) {
      expect(currentStageName(state as IncidentState)).toBe(label)
    }
  })
})

describe('actionLabel', () => {
  it('labels the three allow-listed tools', () => {
    expect(actionLabel('RESTART')).toBe('Restart Service')
    expect(actionLabel('ROLLBACK')).toBe('Rollback Deployment')
    expect(actionLabel('SCALE')).toBe('Scale Service')
  })

  it('returns the raw type for unknown values', () => {
    expect(actionLabel('DELETE' as Action['type'])).toBe('DELETE')
  })
})

describe('verificationLabel', () => {
  it('returns the big final-verification wording', () => {
    expect(verificationLabel('SUCCESS')).toBe('RECOVERY VERIFIED')
    expect(verificationLabel('FAILED')).toBe('RECOVERY FAILED')
    expect(verificationLabel('INCONCLUSIVE')).toBe('VERIFICATION INCONCLUSIVE')
  })

  it('returns the raw status for unknown values', () => {
    expect(verificationLabel('WEIRD' as Verification['status'])).toBe('WEIRD')
  })
})
