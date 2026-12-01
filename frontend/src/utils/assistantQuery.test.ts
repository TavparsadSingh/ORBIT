import { describe, expect, it } from 'vitest'
import type { Approval, IncidentSummary, ServiceSummary } from '../services/api/types'
import { analyzeOperatorQuery } from './assistantQuery'

const NOW = Date.parse('2026-11-27T12:00:00Z')

const SERVICES: ServiceSummary[] = [
  {
    id: 'svc-1',
    name: 'orders-service',
    namespace: 'orbit-demo',
    status: 'HEALTHY',
    restartCount: 0,
    readyReplicas: 2,
    desiredReplicas: 2,
  },
  {
    id: 'svc-2',
    name: 'payments-service',
    namespace: 'orbit-demo',
    status: 'UNHEALTHY',
    restartCount: 4,
    readyReplicas: 1,
    desiredReplicas: 2,
  },
]

const INCIDENTS: IncidentSummary[] = [
  {
    id: 'INC-101',
    serviceId: 'svc-2',
    serviceName: 'payments-service',
    failureType: 'CrashLoopBackOff',
    source: 'MONITORING',
    status: 'DIAGNOSED',
    createdAt: '2026-11-27T10:30:00Z',
  },
]

const APPROVALS: Approval[] = [
  {
    id: 'app-1',
    actionId: 'act-1',
    status: 'PENDING',
    createdAt: '2026-11-27T10:35:00Z',
  },
]

describe('analyzeOperatorQuery', () => {
  it('detects crashes within the last 24 hours', () => {
    const res = analyzeOperatorQuery('Did any services crash in the last 24 hours?', {
      services: SERVICES,
      incidents: INCIDENTS,
      approvals: APPROVALS,
      nowMs: NOW,
    })

    expect(res.headline).toContain('1 crash or degradation signal')
    expect(res.items).toHaveLength(1)
    expect(res.items[0].label).toContain('INC-101')
    expect(res.items[0].linkTo).toBe('/incidents/INC-101')
  })

  it('reports zero crashes when all services are healthy and no crash incidents exist', () => {
    const res = analyzeOperatorQuery('Any crashes in last 24h?', {
      services: [SERVICES[0]],
      incidents: [],
      approvals: [],
      nowMs: NOW,
    })

    expect(res.headline).toContain('No service crashes detected')
    expect(res.items).toHaveLength(0)
  })

  it('lists pending human approvals when asked', () => {
    const res = analyzeOperatorQuery('What approvals are pending?', {
      services: SERVICES,
      incidents: INCIDENTS,
      approvals: APPROVALS,
      nowMs: NOW,
    })

    expect(res.headline).toContain('1 action(s) awaiting human approval')
    expect(res.items).toHaveLength(1)
    expect(res.items[0].linkTo).toBe('/incidents')
  })
})
