import type { Approval, IncidentSummary, ServiceSummary } from '../services/api/types'
import { isTerminal } from './workflow'

export interface AssistantEvidenceItem {
  label: string
  detail: string
  tone: 'ok' | 'warn' | 'danger' | 'info' | 'neutral'
  linkTo: string
}

export interface AssistantAnswer {
  headline: string
  summary: string
  items: AssistantEvidenceItem[]
  queriedAt: string
}

const TWENTY_FOUR_HOURS_MS = 24 * 60 * 60 * 1000

/**
 * Pure, read-only evidence-grounded analyzer over live ORBIT services,
 * incidents, and approvals. Never mutates state or calls execution tools.
 */
export function analyzeOperatorQuery(
  question: string,
  context: {
    services: ServiceSummary[]
    incidents: IncidentSummary[]
    approvals: Approval[]
    nowMs?: number
  },
): AssistantAnswer {
  const q = question.trim().toLowerCase()
  const now = context.nowMs ?? Date.now()
  const queriedAt = new Date(now).toISOString()

  if (q.includes('crash') || q.includes('24') || q.includes('fail') || q.includes('oom') || q.includes('down')) {
    const recentIncidents = context.incidents.filter((inc) => {
      const created = Date.parse(inc.createdAt)
      const within24h = Number.isFinite(created) ? now - created <= TWENTY_FOUR_HOURS_MS : true
      const isCrashLike =
        /crash|oom|error|fail|backoff|unhealthy|degraded/i.test(inc.failureType) ||
        !isTerminal(inc.status)
      return within24h && isCrashLike
    })

    const restartingServices = context.services.filter(
      (svc) => (svc.restartCount ?? 0) > 0 || svc.status !== 'HEALTHY',
    )

    const items: AssistantEvidenceItem[] = [
      ...recentIncidents.map((inc) => ({
        label: `${inc.id} · ${inc.serviceName}`,
        detail: `${inc.failureType} (${inc.status}) — detected ${new Date(inc.createdAt).toLocaleString()}`,
        tone: (inc.status === 'SUCCESS' ? 'ok' : inc.status === 'FAILED' ? 'danger' : 'warn') as
          | 'ok'
          | 'warn'
          | 'danger',
        linkTo: `/incidents/${inc.id}`,
      })),
      ...restartingServices
        .filter((svc) => !recentIncidents.some((inc) => inc.serviceId === svc.id))
        .map((svc) => ({
          label: `${svc.name} (${svc.namespace})`,
          detail: `Status: ${svc.status} · Restarts: ${svc.restartCount ?? 0}`,
          tone: (svc.status === 'UNHEALTHY' ? 'danger' : 'warn') as 'danger' | 'warn',
          linkTo: `/services/${svc.id}`,
        })),
    ]

    if (items.length === 0) {
      return {
        headline: 'No service crashes detected in the last 24 hours',
        summary: `Checked ${context.services.length} registered service(s) and ${context.incidents.length} incident(s). All workloads are healthy with zero crash incidents.`,
        items: [],
        queriedAt,
      }
    }

    return {
      headline: `${items.length} crash or degradation signal(s) found (24h window)`,
      summary: `Found ${recentIncidents.length} matching incident(s) and ${restartingServices.length} service(s) with restarts or degraded health. Select any item below to inspect evidence.`,
      items,
      queriedAt,
    }
  }

  if (q.includes('approv') || q.includes('pending')) {
    if (context.approvals.length === 0) {
      return {
        headline: 'No pending human approvals',
        summary: 'All proposed remediation actions have been reviewed or no actions are awaiting approval.',
        items: [],
        queriedAt,
      }
    }
    return {
      headline: `${context.approvals.length} action(s) awaiting human approval`,
      summary: 'ORBIT requires explicit operator authorization before executing any cluster mutation.',
      items: context.approvals.map((app) => ({
        label: `Approval ${app.id.slice(0, 8)}`,
        detail: `Action ${app.actionId.slice(0, 8)} · Status: ${app.status}`,
        tone: 'warn',
        linkTo: '/incidents',
      })),
      queriedAt,
    }
  }

  if (q.includes('health') || q.includes('status') || q.includes('service') || q.includes('degrad')) {
    const unhealthy = context.services.filter((s) => s.status !== 'HEALTHY')
    return {
      headline:
        unhealthy.length === 0
          ? `All ${context.services.length} services are HEALTHY`
          : `${unhealthy.length} of ${context.services.length} services need attention`,
      summary:
        unhealthy.length === 0
          ? 'All monitored Kubernetes workloads report healthy readiness and normal utilization.'
          : 'Services listed below are currently degraded, unhealthy, or reporting stale telemetry.',
      items: context.services.map((svc) => ({
        label: `${svc.name} (${svc.namespace})`,
        detail: `${svc.status} · Restarts: ${svc.restartCount ?? 0} · Ready: ${svc.readyReplicas ?? '?'}/${svc.desiredReplicas ?? '?'}`,
        tone: svc.status === 'HEALTHY' ? 'ok' : svc.status === 'UNHEALTHY' ? 'danger' : 'warn',
        linkTo: `/services/${svc.id}`,
      })),
      queriedAt,
    }
  }

  // Default: operational summary
  const activeIncidents = context.incidents.filter((i) => !isTerminal(i.status))
  return {
    headline: `ORBIT Snapshot: ${context.services.length} services · ${activeIncidents.length} active incident(s)`,
    summary: `There are ${context.approvals.length} pending approval(s) and ${context.incidents.length} total recorded incident(s). Try asking about 24h crashes, service health, or pending approvals.`,
    items: activeIncidents.slice(0, 5).map((inc) => ({
      label: `${inc.id} · ${inc.serviceName}`,
      detail: `${inc.failureType} · Stage: ${inc.status}`,
      tone: 'warn',
      linkTo: `/incidents/${inc.id}`,
    })),
    queriedAt,
  }
}
