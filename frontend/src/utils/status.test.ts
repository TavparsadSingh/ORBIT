import { describe, expect, it } from 'vitest'
import { statusTone } from './status'

describe('statusTone', () => {
  it('maps healthy-domain states to ok', () => {
    for (const value of ['HEALTHY', 'AVAILABLE', 'APPROVED', 'EXECUTED', 'VERIFIED', 'SUCCESS', 'PASSED', 'RESOLVED', 'COMPLETED', 'STABLE', 'OK', 'NORMAL', 'RUNNING']) {
      expect(statusTone(value)).toBe('ok')
    }
  })

  it('maps pending-domain states to warn', () => {
    for (const value of ['DEGRADED', 'PENDING', 'PENDING_APPROVAL', 'INCONCLUSIVE', 'WARNING', 'PROPOSED', 'WARN']) {
      expect(statusTone(value)).toBe('warn')
    }
  })

  it('maps failure-domain states to danger', () => {
    for (const value of ['UNHEALTHY', 'FAILED', 'REJECTED', 'BLOCKED', 'CRITICAL', 'ERROR']) {
      expect(statusTone(value)).toBe('danger')
    }
  })

  it('maps in-flight domain states to info', () => {
    for (const value of ['INVESTIGATING', 'DIAGNOSED', 'RECOMMENDED', 'EXECUTING', 'VERIFYING']) {
      expect(statusTone(value)).toBe('info')
    }
  })

  it('is case-insensitive', () => {
    expect(statusTone('healthy')).toBe('ok')
    expect(statusTone('failed')).toBe('danger')
    expect(statusTone('Investigating')).toBe('info')
  })

  it('falls back to neutral for null, undefined, empty and unknown values', () => {
    expect(statusTone(null)).toBe('neutral')
    expect(statusTone(undefined)).toBe('neutral')
    expect(statusTone('')).toBe('neutral')
    expect(statusTone('NOT_A_REAL_STATE')).toBe('neutral')
  })
})
