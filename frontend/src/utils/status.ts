/** Visual tone shared by badges, stepper stages and notices. */
export type Tone = 'ok' | 'warn' | 'danger' | 'info' | 'neutral'

/**
 * Domain state → tone (UI §20: use actual domain states, never vague
 * messages). Unknown values fall back to neutral instead of guessing.
 */
const TONE_BY_STATE: Record<string, Tone> = {
  HEALTHY: 'ok',
  AVAILABLE: 'ok',
  APPROVED: 'ok',
  EXECUTED: 'ok',
  VERIFIED: 'ok',
  SUCCESS: 'ok',
  PASSED: 'ok',
  RESOLVED: 'ok',
  COMPLETED: 'ok',
  STABLE: 'ok',
  OK: 'ok',
  NORMAL: 'ok',
  RUNNING: 'ok',

  DEGRADED: 'warn',
  PENDING: 'warn',
  PENDING_APPROVAL: 'warn',
  INCONCLUSIVE: 'warn',
  WARNING: 'warn',
  PROPOSED: 'warn',
  WARN: 'warn',

  UNHEALTHY: 'danger',
  FAILED: 'danger',
  REJECTED: 'danger',
  BLOCKED: 'danger',
  CRITICAL: 'danger',
  ERROR: 'danger',

  INVESTIGATING: 'info',
  DIAGNOSED: 'info',
  RECOMMENDED: 'info',
  EXECUTING: 'info',
  VERIFYING: 'info',
}

export function statusTone(value: string | undefined | null): Tone {
  if (!value) return 'neutral'
  return TONE_BY_STATE[value.toUpperCase()] ?? 'neutral'
}
