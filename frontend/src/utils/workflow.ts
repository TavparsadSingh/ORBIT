import type { ActionType, Incident, IncidentState, VerificationStatus } from '../services/api/types'
import type { Tone } from './status'

/** Workflow states that end the incident loop. */
export const TERMINAL_STATES: IncidentState[] = ['RESOLVED', 'SUCCESS', 'FAILED', 'INCONCLUSIVE', 'REJECTED']

export function isTerminal(state: IncidentState): boolean {
  return TERMINAL_STATES.includes(state)
}

/** One step of the closed loop shown on the incident screen (UI §9/§10). */
export interface Stage {
  key: string
  label: string
  tone: Tone
  current: boolean
}

interface StageDef {
  key: string
  label: string
  done: boolean
  failed?: boolean
  warn?: boolean
}

export function workflowStages(incident: Incident): Stage[] {
  const rejected = incident.approval?.status === 'REJECTED' || incident.action?.state === 'REJECTED'
  const actionState = incident.action?.state
  const defs: StageDef[] = [
    { key: 'evidence', label: 'Evidence', done: incident.evidence !== null },
    { key: 'diagnosis', label: 'Diagnosis', done: incident.diagnosis !== null },
    { key: 'recommendation', label: 'Recommendation', done: incident.action !== null },
    {
      key: 'approval',
      label: 'Policy / Approval',
      done: incident.approval !== null && incident.approval.status !== 'PENDING',
      failed: rejected,
    },
    {
      key: 'execution',
      label: 'Execution',
      done: actionState === 'EXECUTED' || actionState === 'VERIFIED' || actionState === 'FAILED',
      failed: actionState === 'FAILED',
    },
    {
      key: 'verification',
      label: 'Verification',
      done: incident.verification !== null,
      failed: incident.verification?.status === 'FAILED',
      warn: incident.verification?.status === 'INCONCLUSIVE',
    },
  ]

  let currentAssigned = false
  return defs.map((def) => {
    if (def.failed) return { key: def.key, label: def.label, tone: 'danger' as Tone, current: false }
    if (def.done) {
      return { key: def.key, label: def.label, tone: def.warn ? ('warn' as Tone) : ('ok' as Tone), current: false }
    }
    if (!currentAssigned) {
      currentAssigned = true
      return { key: def.key, label: def.label, tone: 'info' as Tone, current: true }
    }
    return { key: def.key, label: def.label, tone: 'neutral' as Tone, current: false }
  })
}

/** Short "where are we now" label for the incident summary (UI §10). */
export function currentStageName(state: IncidentState): string {
  switch (state) {
    case 'INVESTIGATING':
      return 'Evidence'
    case 'DIAGNOSED':
      return 'Diagnosis'
    case 'RECOMMENDED':
      return 'Recommendation'
    case 'PENDING_APPROVAL':
      return 'Policy / Approval'
    case 'APPROVED':
    case 'EXECUTING':
    case 'EXECUTED':
      return 'Execution'
    case 'VERIFYING':
      return 'Verification'
    case 'RESOLVED':
    case 'SUCCESS':
      return 'Complete — recovery verified'
    case 'FAILED':
      return 'Recovery failed'
    case 'INCONCLUSIVE':
      return 'Verification inconclusive'
    case 'REJECTED':
      return 'Stopped — action rejected'
    default:
      return state
  }
}

/** Human label for the three allow-listed Phase 1 tools (UI §13/§16). */
export function actionLabel(type: ActionType): string {
  switch (type) {
    case 'RESTART':
      return 'Restart Service'
    case 'ROLLBACK':
      return 'Rollback Deployment'
    case 'SCALE':
      return 'Scale Service'
    default:
      return type
  }
}

/** Big final-verification wording (UI §17). */
export function verificationLabel(status: VerificationStatus): string {
  switch (status) {
    case 'SUCCESS':
      return 'RECOVERY VERIFIED'
    case 'FAILED':
      return 'RECOVERY FAILED'
    case 'INCONCLUSIVE':
      return 'VERIFICATION INCONCLUSIVE'
    default:
      return status
  }
}
