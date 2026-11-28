import type {
  Action,
  ActionType,
  AuditEvent,
  DiagnosisDetail,
  EvidenceBundle,
  Incident,
  MetricSummary,
  PolicyEvaluation,
  Project,
  RecommendationResponse,
  RiskLevel,
  ServiceDetails,
  VerificationStatus,
} from '../api/types'

/**
 * In-browser mock store: seed data + workflow templates.
 *
 * Implements the documented contract (docs/API_AND_TOOLS.md) only — no
 * invented endpoints. Content follows the examples in API_AND_TOOLS.md and
 * docs/UI_UX_REQUIREMENTS.md (services orders/payments/inventory in the
 * orbit-demo namespace, incidents INC-001..INC-004).
 */

/** Mock login credentials (demo only, in-memory — no real identity store). */
export const MOCK_CREDENTIALS = { username: 'operator', password: 'orbit' } as const

/** A seeded incident carries the verification result the mock will simulate. */
export interface MockIncidentRecord extends Incident {
  expectedVerificationOutcome: VerificationStatus
}

export interface MockStore {
  projects: Project[]
  services: ServiceDetails[]
  incidents: MockIncidentRecord[]
  audit: Record<string, AuditEvent[]>
  counters: {
    incident: number
    diagnosis: number
    action: number
    approval: number
    verification: number
  }
}

/* ------------------------------------------------------------------ helpers */

interface SeedAuditEntry {
  t: string
  label: string
  detail?: string
}

function seedAudit(entries: SeedAuditEntry[]): AuditEvent[] {
  return entries.map((entry, index) => ({
    id: `audit-${index + 1}`,
    timestamp: entry.t,
    label: entry.label,
    detail: entry.detail,
  }))
}

/* ------------------------------------------------------------------ service */

const services: ServiceDetails[] = [
  {
    id: 'svc-orders',
    name: 'orders',
    namespace: 'orbit-demo',
    status: 'HEALTHY',
    projectId: 'project-1',
    workload: 'deployment/orders',
    deployment: {
      name: 'orders',
      image: 'orbit-demo/orders:1.4.2',
      revision: 7,
      previousRevision: 6,
      replicas: 3,
      availableReplicas: 3,
      updatedAt: '2026-10-06T11:20:00+05:30',
    },
    health: { readyReplicas: 3, restartsLastHour: 0, lastScannedAt: '2026-10-07T10:00:00+05:30' },
  },
  {
    id: 'svc-payments',
    name: 'payments',
    namespace: 'orbit-demo',
    status: 'DEGRADED',
    projectId: 'project-1',
    workload: 'deployment/payments',
    deployment: {
      name: 'payments',
      image: 'orbit-demo/payments:2.1.1',
      revision: 5,
      previousRevision: 4,
      replicas: 2,
      availableReplicas: 1,
      updatedAt: '2026-10-07T09:02:00+05:30',
    },
    health: { readyReplicas: 1, restartsLastHour: 6, lastScannedAt: '2026-10-07T10:00:00+05:30' },
  },
  {
    id: 'svc-inventory',
    name: 'inventory',
    namespace: 'orbit-demo',
    status: 'HEALTHY',
    projectId: 'project-1',
    workload: 'deployment/inventory',
    deployment: {
      name: 'inventory',
      image: 'orbit-demo/inventory:0.9.5',
      revision: 2,
      previousRevision: 1,
      replicas: 2,
      availableReplicas: 2,
      updatedAt: '2026-10-05T16:45:00+05:30',
    },
    health: { readyReplicas: 2, restartsLastHour: 0, lastScannedAt: '2026-10-07T10:00:00+05:30' },
  },
]

/** Last known-good image per service — target of a simulated ROLLBACK. */
export const ROLLBACK_IMAGES: Record<string, string> = {
  'svc-payments': 'orbit-demo/payments:2.1.0',
  'svc-orders': 'orbit-demo/orders:1.4.1',
  'svc-inventory': 'orbit-demo/inventory:0.9.4',
}

/* ------------------------------------------------------------------ evidence */

function imagePullEvidence(service: ServiceDetails): EvidenceBundle {
  return {
    kubernetes: {
      pods: [
        { name: 'payments-7d9f8c6b5-x2k9l', phase: 'Pending', ready: '0/1', restarts: 0, reason: 'ImagePullBackOff' },
        { name: 'payments-7d9f8c6b5-m4n8p', phase: 'Pending', ready: '0/1', restarts: 0, reason: 'ErrImagePull' },
      ],
      notes: 'ReplicaSet payments-7d9f8c6b5 cannot become ready: image pull is failing on both pods.',
    },
    events: [
      { time: '2026-10-07T09:12:44+05:30', type: 'Warning', reason: 'Failed', message: 'Failed to pull image "orbit-demo/payments:2.1.1": manifest unknown: manifest unknown' },
      { time: '2026-10-07T09:12:45+05:30', type: 'Warning', reason: 'ErrImagePull', message: 'Error reading remote image "orbit-demo/payments:2.1.1"' },
      { time: '2026-10-07T09:14:10+05:30', type: 'Warning', reason: 'ImagePullBackOff', message: 'Back-off pulling image "orbit-demo/payments:2.1.1"' },
    ],
    logs: [
      { time: '2026-10-07T09:12:44+05:30', level: 'ERROR', message: 'failed to pull image orbit-demo/payments:2.1.1: manifest unknown' },
      { time: '2026-10-07T09:13:20+05:30', level: 'WARN', message: 'retrying image pull (attempt 5)' },
      { time: '2026-10-07T09:14:10+05:30', level: 'INFO', message: 'kubelet sync loop: pod payments-7d9f8c6b5-x2k9l waiting on image' },
    ],
    metrics: {
      summary: [
        { name: 'payments_ready_replicas', value: '0/2', state: 'CRITICAL' },
        { name: 'payments_image_pull_errors_total', value: '12', state: 'CRITICAL' },
        { name: 'payments_request_rate', value: '0.0/s', state: 'WARNING' },
      ],
    },
    deployment: { ...service.deployment! },
  }
}

function crashLoopEvidence(service: ServiceDetails): EvidenceBundle {
  return {
    kubernetes: {
      pods: [
        { name: 'orders-6c8d5f4b7-t8wq2', phase: 'Running', ready: '0/1', restarts: 14, reason: 'CrashLoopBackOff' },
      ],
      notes: 'Container restarts every ~40s; readiness never succeeds.',
    },
    events: [
      { time: '2026-10-06T15:39:02+05:30', type: 'Warning', reason: 'Killing', message: 'Container orders failed, will be restarted' },
      { time: '2026-10-06T15:39:40+05:30', type: 'Warning', reason: 'Unhealthy', message: 'Readiness probe failed: connection refused' },
      { time: '2026-10-06T15:39:45+05:30', type: 'Warning', reason: 'BackOff', message: 'Back-off restarting failed container orders' },
      { time: '2026-10-06T15:40:12+05:30', type: 'Normal', reason: 'Pulled', message: 'Container image "orbit-demo/orders:1.4.2" already present on machine' },
    ],
    logs: [
      { time: '2026-10-06T15:39:41+05:30', level: 'ERROR', message: 'shutdown hook exceeded 30s: worker-3 still holding checkout lock' },
      { time: '2026-10-06T15:39:42+05:30', level: 'WARN', message: 'stale lock /var/lib/orders/checkout.lock detected after failed graceful shutdown' },
      { time: '2026-10-06T15:39:44+05:30', level: 'INFO', message: 'starting orders 1.4.2 (restart attempt 15)' },
    ],
    metrics: {
      summary: [
        { name: 'orders_container_restarts', value: '14', state: 'CRITICAL' },
        { name: 'orders_ready_replicas', value: '0/3', state: 'CRITICAL' },
        { name: 'orders_request_rate', value: '0.0/s', state: 'WARNING' },
      ],
    },
    deployment: { ...service.deployment! },
  }
}

function oomEvidence(service: ServiceDetails): EvidenceBundle {
  return {
    kubernetes: {
      pods: [
        { name: 'payments-5c7f9d6e4-b9r7x', phase: 'Running', ready: '0/1', restarts: 3, reason: 'OOMKilled' },
      ],
      notes: 'Container killed by the kernel after exceeding the 512Mi memory limit.',
    },
    events: [
      { time: '2026-10-06T20:08:12+05:30', type: 'Warning', reason: 'OOMKilling', message: 'Container payments exceeded memory limit 512Mi' },
      { time: '2026-10-06T20:10:31+05:30', type: 'Warning', reason: 'BackOff', message: 'Back-off restarting failed container payments' },
      { time: '2026-10-06T20:11:02+05:30', type: 'Normal', reason: 'Scheduled', message: 'Successfully assigned orbit-demo/payments-5c7f9d6e4-b9r7x to node' },
    ],
    logs: [
      { time: '2026-10-06T20:08:10+05:30', level: 'WARN', message: 'heap usage 96% of 512Mi during batch reconciliation' },
      { time: '2026-10-06T20:08:11+05:30', level: 'ERROR', message: 'java.lang.OutOfMemoryError: Java heap space at reconciliation.BatchRunner.run' },
      { time: '2026-10-06T20:08:12+05:30', level: 'ERROR', message: 'container terminated with exit code 137 (OOMKilled)' },
    ],
    metrics: {
      summary: [
        { name: 'payments_container_memory_working_set', value: '511Mi / 512Mi', state: 'CRITICAL' },
        { name: 'payments_oom_kills_total', value: '3', state: 'CRITICAL' },
        { name: 'payments_http_error_rate', value: '2.1%', state: 'WARNING' },
      ],
    },
    deployment: { ...service.deployment! },
  }
}

function latencyEvidence(service: ServiceDetails): EvidenceBundle {
  const pod = `${service.name}-5f7b9d4c8-k7j3h`
  return {
    kubernetes: {
      pods: [{ name: pod, phase: 'Running', ready: '2/2', restarts: 1 }],
      notes: 'Pods are ready but readiness probes intermittently exceed the 2s timeout.',
    },
    events: [
      { time: '2026-10-07T10:12:33+05:30', type: 'Warning', reason: 'Unhealthy', message: 'Readiness probe failed: HTTP probe timed out after 2s' },
      { time: '2026-10-07T10:15:04+05:30', type: 'Normal', reason: 'ScalingReplicaSet', message: 'Scaled up replica set inventory-5f7b9d4c8 to 2' },
    ],
    logs: [
      { time: '2026-10-07T10:14:18+05:30', level: 'WARN', message: 'inventory lookup took 1842ms (objective 500ms)' },
      { time: '2026-10-07T10:15:51+05:30', level: 'WARN', message: 'inventory lookup took 2310ms; connection pool saturated (20/20)' },
      { time: '2026-10-07T10:16:12+05:30', level: 'INFO', message: 'batch cache warm-up still running after 90s' },
    ],
    metrics: {
      summary: [
        { name: 'inventory_p95_latency_ms', value: '812ms', state: 'CRITICAL' },
        { name: 'inventory_ready_replicas', value: '2/2', state: 'OK' },
        { name: 'inventory_connection_pool_usage', value: '20/20', state: 'WARNING' },
      ],
    },
    deployment: { ...service.deployment! },
  }
}

function genericEvidence(service: ServiceDetails): EvidenceBundle {
  const degraded = service.status !== 'HEALTHY'
  const deployment = service.deployment!
  const health = service.health!
  const metrics: MetricSummary[] = [
    { name: `${service.name}_ready_replicas`, value: `${health.readyReplicas}/${deployment.replicas}`, state: degraded ? 'WARNING' : 'OK' },
    { name: `${service.name}_restarts_last_hour`, value: String(health.restartsLastHour), state: health.restartsLastHour > 0 ? 'WARNING' : 'OK' },
    { name: `${service.name}_http_error_rate`, value: degraded ? '1.3%' : '0.1%', state: degraded ? 'WARNING' : 'OK' },
  ]
  return {
    kubernetes: {
      pods: [
        {
          name: `${service.name}-5d7c9f4a6-p2m4q`,
          phase: 'Running',
          ready: degraded ? '1/2' : '2/2',
          restarts: health.restartsLastHour,
        },
      ],
      notes: `Current cluster state for ${service.namespace}/${service.name} at scan time.`,
    },
    events: degraded
      ? [{ time: '2026-10-07T10:08:00+05:30', type: 'Warning', reason: 'Unhealthy', message: 'Readiness probe failed: HTTP 503' }]
      : [{ time: '2026-10-07T10:02:10+05:30', type: 'Normal', reason: 'Pulled', message: 'Container image already present on machine' }],
    logs: degraded
      ? [{ time: '2026-10-07T10:08:02+05:30', level: 'WARN', message: 'request latency above threshold (780ms)' }]
      : [{ time: '2026-10-07T10:05:00+05:30', level: 'INFO', message: 'health check OK' }],
    metrics: { summary: metrics },
    deployment: { ...deployment },
  }
}

export function synthesizeEvidence(record: MockIncidentRecord, service: ServiceDetails): EvidenceBundle {
  switch (record.failureType) {
    case 'ImagePullBackOff':
      return imagePullEvidence(service)
    case 'CrashLoopBackOff':
      return crashLoopEvidence(service)
    case 'OOMKilled':
      return oomEvidence(service)
    case 'HighLatency':
      return latencyEvidence(service)
    default:
      return genericEvidence(service)
  }
}

/* ----------------------------------------------------------------- diagnosis */

interface DiagnosisTemplate {
  category: string
  summary: string
  confidence: number
  evidenceReferences: string[]
  explanation: string
}

const DIAGNOSIS_TEMPLATES: Record<string, DiagnosisTemplate> = {
  ImagePullBackOff: {
    category: 'IMAGE_PULL_FAILURE',
    summary: 'Container image orbit-demo/payments:2.1.1 cannot be pulled from the registry.',
    confidence: 0.94,
    evidenceReferences: ['kubernetes.pods.waiting_reason', 'events.image_pull_failure', 'deployment.current_image'],
    explanation:
      'Both payment pods are stuck in ImagePullBackOff. The registry returns "manifest unknown" for the image referenced by revision 5, which was pushed 12 minutes before the rollout. Revision 4 (image 2.1.0) was healthy, so the deployment points at an unavailable image tag.',
  },
  CrashLoopBackOff: {
    category: 'CRASH_LOOP',
    summary: 'Container is repeatedly failing after startup due to a stale checkout lock.',
    confidence: 0.91,
    evidenceReferences: ['kubernetes.pod.status', 'events.backoff', 'logs.startup_error'],
    explanation:
      'The checkout worker was not released during the previous graceful shutdown, so every start blocks on the lock and exits. The restart counter rises by one roughly every 40 seconds and readiness never succeeds. A bounded restart clears the wedged process state.',
  },
  OOMKilled: {
    category: 'OOM_KILLED',
    summary: 'Container exceeds the 512Mi memory limit during batch reconciliation.',
    confidence: 0.89,
    evidenceReferences: ['kubernetes.container.last_termination', 'events.oom_kill', 'logs.out_of_memory'],
    explanation:
      'Heap usage climbs to 96% during the reconciliation batch and the kernel kills the container (exit 137). Three OOM kills in ten minutes show the current revision cannot finish the batch inside the memory limit; the previous revision used a smaller batch window.',
  },
  HighLatency: {
    category: 'PERFORMANCE_DEGRADATION',
    summary: 'Inventory queries exceed the 500ms latency objective; the connection pool saturates.',
    confidence: 0.87,
    evidenceReferences: ['metrics.p95_latency', 'events.readiness_probe_timeout', 'logs.slow_query'],
    explanation:
      'p95 latency reached 812ms and the connection pool is fully used (20/20) during the morning load peak. Replicas are ready but there is no capacity headroom, which also causes intermittent readiness timeouts.',
  },
  default: {
    category: 'SERVICE_DEGRADATION',
    summary: 'Service health signals deviate from the expected baseline.',
    confidence: 0.72,
    evidenceReferences: ['kubernetes.pod.status', 'metrics.service_health'],
    explanation:
      'Evidence was collected and shows degraded signals for this service. Review the evidence categories above to confirm the symptoms before generating a recommendation.',
  },
}

export function buildDiagnosisDetail(record: MockIncidentRecord): DiagnosisDetail {
  const direct = DIAGNOSIS_TEMPLATES[record.failureType]
  if (direct) return { ...direct, evidenceReferences: [...direct.evidenceReferences] }
  const current = record.diagnosis?.diagnosis.category
  if (current) {
    const match = Object.values(DIAGNOSIS_TEMPLATES).find((template) => template.category === current)
    if (match) return { ...match, evidenceReferences: [...match.evidenceReferences] }
  }
  const fallback = DIAGNOSIS_TEMPLATES.default
  return { ...fallback, evidenceReferences: [...fallback.evidenceReferences] }
}

/* ------------------------------------------------------------ recommendation */

interface RecommendationTemplate {
  type: ActionType
  riskLevel: RiskLevel
  reason: string
  expectedVerification: string
  policyReason: string
}

const RECOMMENDATION_TEMPLATES: Record<string, RecommendationTemplate> = {
  IMAGE_PULL_FAILURE: {
    type: 'ROLLBACK',
    riskLevel: 'HIGH',
    reason: 'Current deployment references an unavailable image; rolling back to the last known-good revision restores service without new artifacts.',
    expectedVerification: 'Rollout completes on the previous revision with all replicas available and image pull errors stop.',
    policyReason: 'Rollback changes deployment state; the action is allow-listed and bounded to the previous revision.',
  },
  CRASH_LOOP: {
    type: 'RESTART',
    riskLevel: 'MEDIUM',
    reason: 'Restarting the service clears the wedged worker state; the failure is transient, not a code defect.',
    expectedVerification: 'All replicas report ready and the restart counter stops increasing for 15 minutes.',
    policyReason: 'Restart is a bounded, allow-listed recovery action.',
  },
  OOM_KILLED: {
    type: 'ROLLBACK',
    riskLevel: 'HIGH',
    reason: 'Rolling back to the last revision restores the smaller batch window that fit within the memory limit.',
    expectedVerification: 'Container memory stays below the 512Mi limit with no OOM kills for 15 minutes and all replicas available.',
    policyReason: 'Rollback changes deployment state; memory pressure requires an operator-approved bounded action.',
  },
  PERFORMANCE_DEGRADATION: {
    type: 'SCALE',
    riskLevel: 'MEDIUM',
    reason: 'Adding one replica distributes load and restores latency headroom; scaling is reversible and bounded.',
    expectedVerification: 'Replicas scale to 3/3 available and p95 latency returns below the 500ms objective.',
    policyReason: 'Scaling changes replica count within the allowed maximum; capacity changes require approval.',
  },
  default: {
    type: 'RESTART',
    riskLevel: 'MEDIUM',
    reason: 'Restart is the smallest bounded recovery action supported by the observed symptoms.',
    expectedVerification: 'All replicas report ready and health signals return to baseline.',
    policyReason: 'Restart is a bounded, allow-listed recovery action.',
  },
}

export function buildRecommendation(category: string): RecommendationTemplate {
  return RECOMMENDATION_TEMPLATES[category] ?? RECOMMENDATION_TEMPLATES.default
}

export function buildPolicy(riskLevel: RiskLevel, policyReason: string): PolicyEvaluation {
  return { result: 'PASSED', approvalRequired: true, reason: `${policyReason} Risk classification: ${riskLevel}.` }
}

/** Documented response subset — API_AND_TOOLS.md §11.1 example fields only. */
export function toRecommendationResponse(action: Action): RecommendationResponse {
  return {
    actionId: action.id,
    action: {
      type: action.type,
      targetServiceId: action.targetServiceId,
      riskLevel: action.riskLevel,
      approvalRequired: action.approvalRequired,
      reason: action.reason,
    },
  }
}

/* ---------------------------------------------------------------------- seed */

function seedIncident001(): MockIncidentRecord {
  return {
    id: 'INC-001',
    serviceId: 'svc-payments',
    serviceName: 'payments',
    namespace: 'orbit-demo',
    failureType: 'ImagePullBackOff',
    source: 'OPERATOR',
    status: 'PENDING_APPROVAL',
    createdAt: '2026-10-07T09:15:00+05:30',
    outcome: undefined,
    description: 'Payments pods cannot start after the 2.1.1 rollout; operators see checkout errors.',
    expectedVerificationOutcome: 'SUCCESS',
    evidence: imagePullEvidence(services[1]),
    diagnosis: {
      diagnosisId: 'diag-001',
      incidentId: 'INC-001',
      status: 'COMPLETED',
      diagnosis: buildDiagnosisDetail({ failureType: 'ImagePullBackOff' } as MockIncidentRecord),
    },
    action: {
      id: 'action-001',
      incidentId: 'INC-001',
      type: 'ROLLBACK',
      targetServiceId: 'svc-payments',
      riskLevel: 'HIGH',
      approvalRequired: true,
      reason: 'Current deployment references an unavailable image; rolling back to the last known-good revision restores service without new artifacts.',
      state: 'PENDING_APPROVAL',
      policy: buildPolicy('HIGH', 'Rollback changes deployment state; the action is allow-listed and bounded to the previous revision.'),
      expectedVerification: 'Rollout completes on the previous revision with all replicas available and image pull errors stop.',
      createdAt: '2026-10-07T09:16:10+05:30',
      updatedAt: '2026-10-07T09:16:10+05:30',
    },
    approval: {
      id: 'approval-001',
      actionId: 'action-001',
      incidentId: 'INC-001',
      status: 'PENDING',
      requestedAt: '2026-10-07T09:16:10+05:30',
    },
    verification: null,
  }
}

function seedIncident002(): MockIncidentRecord {
  return {
    id: 'INC-002',
    serviceId: 'svc-orders',
    serviceName: 'orders',
    namespace: 'orbit-demo',
    failureType: 'CrashLoopBackOff',
    source: 'MONITORING',
    status: 'RESOLVED',
    createdAt: '2026-10-06T15:40:00+05:30',
    outcome: 'Recovery verified — orders healthy at 3/3 replicas.',
    description: 'Monitoring detected orders in CrashLoopBackOff with zero ready replicas.',
    expectedVerificationOutcome: 'SUCCESS',
    evidence: crashLoopEvidence(services[0]),
    diagnosis: {
      diagnosisId: 'diag-002',
      incidentId: 'INC-002',
      status: 'COMPLETED',
      diagnosis: buildDiagnosisDetail({ failureType: 'CrashLoopBackOff' } as MockIncidentRecord),
    },
    action: {
      id: 'action-002',
      incidentId: 'INC-002',
      type: 'RESTART',
      targetServiceId: 'svc-orders',
      riskLevel: 'MEDIUM',
      approvalRequired: true,
      reason: 'Restarting the service clears the wedged worker state; the failure is transient, not a code defect.',
      state: 'VERIFIED',
      policy: buildPolicy('MEDIUM', 'Restart is a bounded, allow-listed recovery action.'),
      expectedVerification: 'All replicas report ready and the restart counter stops increasing for 15 minutes.',
      createdAt: '2026-10-06T15:43:00+05:30',
      updatedAt: '2026-10-06T15:54:00+05:30',
    },
    approval: {
      id: 'approval-002',
      actionId: 'action-002',
      incidentId: 'INC-002',
      status: 'APPROVED',
      requestedAt: '2026-10-06T15:44:00+05:30',
      comment: 'Approved after reviewing the evidence.',
      decidedBy: 'operator',
      decidedAt: '2026-10-06T15:50:00+05:30',
    },
    verification: {
      verificationId: 'verify-001',
      actionId: 'action-002',
      status: 'SUCCESS',
      checks: { kubernetesHealth: 'HEALTHY', deploymentState: 'AVAILABLE', applicationHealth: 'HEALTHY', relevantMetrics: 'STABLE' },
      startedAt: '2026-10-06T15:53:00+05:30',
      completedAt: '2026-10-06T15:54:00+05:30',
    },
  }
}

function seedIncident003(): MockIncidentRecord {
  return {
    id: 'INC-003',
    serviceId: 'svc-inventory',
    serviceName: 'inventory',
    namespace: 'orbit-demo',
    failureType: 'HighLatency',
    source: 'OPERATOR',
    status: 'INVESTIGATING',
    createdAt: '2026-10-07T10:20:00+05:30',
    outcome: undefined,
    description: 'Inventory p95 latency is above 800ms since 10:05; customers report slow cart updates.',
    expectedVerificationOutcome: 'SUCCESS',
    evidence: null,
    diagnosis: null,
    action: null,
    approval: null,
    verification: null,
  }
}

function seedIncident004(): MockIncidentRecord {
  return {
    id: 'INC-004',
    serviceId: 'svc-payments',
    serviceName: 'payments',
    namespace: 'orbit-demo',
    failureType: 'OOMKilled',
    source: 'MONITORING',
    status: 'FAILED',
    createdAt: '2026-10-06T20:05:00+05:30',
    outcome: 'Verification failed: recovery not confirmed — manual escalation required.',
    description: 'Monitoring detected payments restarted three times with OOMKilled.',
    expectedVerificationOutcome: 'FAILED',
    evidence: oomEvidence(services[1]),
    diagnosis: {
      diagnosisId: 'diag-003',
      incidentId: 'INC-004',
      status: 'COMPLETED',
      diagnosis: buildDiagnosisDetail({ failureType: 'OOMKilled' } as MockIncidentRecord),
    },
    action: {
      id: 'action-003',
      incidentId: 'INC-004',
      type: 'ROLLBACK',
      targetServiceId: 'svc-payments',
      riskLevel: 'HIGH',
      approvalRequired: true,
      reason: 'Rolling back to the last revision restores the smaller batch window that fit within the memory limit.',
      state: 'EXECUTED',
      policy: buildPolicy('HIGH', 'Rollback changes deployment state; memory pressure requires an operator-approved bounded action.'),
      expectedVerification: 'Container memory stays below the 512Mi limit with no OOM kills for 15 minutes and all replicas available.',
      createdAt: '2026-10-06T20:08:00+05:30',
      updatedAt: '2026-10-06T20:11:00+05:30',
    },
    approval: {
      id: 'approval-003',
      actionId: 'action-003',
      incidentId: 'INC-004',
      status: 'APPROVED',
      requestedAt: '2026-10-06T20:08:00+05:30',
      comment: 'Approved to attempt rollback; monitor memory closely.',
      decidedBy: 'operator',
      decidedAt: '2026-10-06T20:09:00+05:30',
    },
    verification: {
      verificationId: 'verify-002',
      actionId: 'action-003',
      status: 'FAILED',
      checks: { kubernetesHealth: 'HEALTHY', deploymentState: 'AVAILABLE', applicationHealth: 'DEGRADED', relevantMetrics: 'CRITICAL' },
      startedAt: '2026-10-06T20:12:00+05:30',
      completedAt: '2026-10-06T20:14:00+05:30',
    },
  }
}

const seededAudit: Record<string, AuditEvent[]> = {
  'INC-001': seedAudit([
    { t: '2026-10-07T09:15:00+05:30', label: 'Incident Created', detail: 'Source OPERATOR — payments: ImagePullBackOff' },
    { t: '2026-10-07T09:15:20+05:30', label: 'Evidence Collected', detail: 'Kubernetes state, events, logs, metrics, deployment' },
    { t: '2026-10-07T09:16:00+05:30', label: 'Diagnosis Created', detail: 'IMAGE_PULL_FAILURE — confidence 94%' },
    { t: '2026-10-07T09:16:10+05:30', label: 'Recommendation Created', detail: 'ROLLBACK target svc-payments — risk HIGH' },
    { t: '2026-10-07T09:16:10+05:30', label: 'Policy Evaluated', detail: 'PASSED — allow-listed action; approval required' },
    { t: '2026-10-07T09:16:10+05:30', label: 'Approval Requested', detail: 'Waiting for human approval' },
  ]),
  'INC-002': seedAudit([
    { t: '2026-10-06T15:40:00+05:30', label: 'Incident Created', detail: 'Source MONITORING — orders: CrashLoopBackOff' },
    { t: '2026-10-06T15:41:00+05:30', label: 'Evidence Collected', detail: 'Kubernetes state, events, logs, metrics, deployment' },
    { t: '2026-10-06T15:42:00+05:30', label: 'Diagnosis Created', detail: 'CRASH_LOOP — confidence 91%' },
    { t: '2026-10-06T15:43:00+05:30', label: 'Recommendation Created', detail: 'RESTART target svc-orders — risk MEDIUM' },
    { t: '2026-10-06T15:43:10+05:30', label: 'Policy Evaluated', detail: 'PASSED — allow-listed action; approval required' },
    { t: '2026-10-06T15:44:00+05:30', label: 'Approval Requested', detail: 'Waiting for human approval' },
    { t: '2026-10-06T15:50:00+05:30', label: 'Approval Granted', detail: 'Approved by operator: Approved after reviewing the evidence.' },
    { t: '2026-10-06T15:51:00+05:30', label: 'Action Executed', detail: 'Execution SUCCESS — RESTART svc-orders (recovery pending verification)' },
    { t: '2026-10-06T15:53:00+05:30', label: 'Verification Started', detail: 'Collecting fresh post-action evidence' },
    { t: '2026-10-06T15:54:00+05:30', label: 'Verification Completed', detail: 'SUCCESS — all checks passed' },
    { t: '2026-10-06T15:54:00+05:30', label: 'Recovery Verified', detail: 'Closed loop: recovery confirmed with fresh evidence' },
  ]),
  'INC-003': seedAudit([
    { t: '2026-10-07T10:20:00+05:30', label: 'Incident Created', detail: 'Source OPERATOR — inventory: HighLatency' },
  ]),
  'INC-004': seedAudit([
    { t: '2026-10-06T20:05:00+05:30', label: 'Incident Created', detail: 'Source MONITORING — payments: OOMKilled' },
    { t: '2026-10-06T20:06:00+05:30', label: 'Evidence Collected', detail: 'Kubernetes state, events, logs, metrics, deployment' },
    { t: '2026-10-06T20:07:00+05:30', label: 'Diagnosis Created', detail: 'OOM_KILLED — confidence 89%' },
    { t: '2026-10-06T20:08:00+05:30', label: 'Recommendation Created', detail: 'ROLLBACK target svc-payments — risk HIGH' },
    { t: '2026-10-06T20:08:10+05:30', label: 'Policy Evaluated', detail: 'PASSED — allow-listed action; approval required' },
    { t: '2026-10-06T20:08:20+05:30', label: 'Approval Requested', detail: 'Waiting for human approval' },
    { t: '2026-10-06T20:09:00+05:30', label: 'Approval Granted', detail: 'Approved by operator: Approved to attempt rollback; monitor memory closely.' },
    { t: '2026-10-06T20:11:00+05:30', label: 'Action Executed', detail: 'Execution SUCCESS — ROLLBACK svc-payments (recovery pending verification)' },
    { t: '2026-10-06T20:12:00+05:30', label: 'Verification Started', detail: 'Collecting fresh post-action evidence' },
    { t: '2026-10-06T20:14:00+05:30', label: 'Verification Completed', detail: 'FAILED — application health DEGRADED, relevant metrics CRITICAL' },
  ]),
}

/** Fresh in-memory store (module-level; resets on page reload only). */
export function createMockStore(): MockStore {
  return {
    projects: [{ id: 'project-1', name: 'ORBIT Demo' }],
    services: services.map((service) => ({ ...service, deployment: { ...service.deployment! }, health: { ...service.health! } })),
    incidents: [seedIncident001(), seedIncident002(), seedIncident003(), seedIncident004()],
    audit: Object.fromEntries(Object.entries(seededAudit).map(([id, events]) => [id, events.map((event) => ({ ...event })) ])),
    counters: { incident: 5, diagnosis: 4, action: 4, approval: 4, verification: 3 },
  }
}
