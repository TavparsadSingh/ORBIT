import type { OrbitApi } from '../api/orbitApi'
import type {
  Action,
  Approval,
  AuditEvent,
  ClusterTarget,
  Diagnosis,
  EvidenceBundle,
  Incident,
  IncidentSummary,
  ServiceDetails,
  User,
  VerificationChecks,
  VerificationStatus,
} from '../api/types'
import { ApiCallError } from '../api/types'
import {
  buildDiagnosisDetail,
  buildPolicy,
  buildRecommendation,
  createMockStore,
  MOCK_CREDENTIALS,
  ROLLBACK_IMAGES,
  synthesizeEvidence,
  toRecommendationResponse,
} from './data'
import type { MockIncidentRecord, MockStore } from './data'
import { createEvaluationSnapshot } from './evaluationData'

/**
 * In-browser implementation of the documented ORBIT API contract.
 *
 * Behaviour mirrors docs/API_AND_TOOLS.md: documented endpoints only,
 * documented error codes (§3.4), allow-list + policy + approval enforcement
 * before execution (§12.2), fresh post-action verification (§14.1), and a
 * chronological audit trail (§15.1). All methods require a mock session except
 * login, so unauthenticated access fails closed just like the real backend.
 */

const READ_DELAY = 200
const WRITE_DELAY = 400
const DIAGNOSIS_DELAY = 600
const EXECUTE_DELAY = 700
const VERIFY_DELAY = 900

const ALLOWED_ACTIONS = ['RESTART', 'ROLLBACK', 'SCALE'] as const

/** Demo-only targets. The mock never reads a real kubeconfig or cluster. */
const mockTargets = new Map<string, ClusterTarget[]>()

function targetsFor(projectId: string): ClusterTarget[] {
  const existing = mockTargets.get(projectId)
  if (existing) return existing
  const seeded: ClusterTarget[] = [{
    id: `target-${projectId}`,
    name: 'local-kind',
    contextName: 'kind-orbit-cluster',
    credentialRef: 'local-kind',
    allowedNamespaces: ['orbit-demo'],
    enabled: true,
  }]
  mockTargets.set(projectId, seeded)
  return seeded
}

const CHECKS_BY_OUTCOME: Record<VerificationStatus, VerificationChecks> = {
  SUCCESS: { kubernetesHealth: 'HEALTHY', deploymentState: 'AVAILABLE', applicationHealth: 'HEALTHY', relevantMetrics: 'STABLE' },
  FAILED: { kubernetesHealth: 'HEALTHY', deploymentState: 'AVAILABLE', applicationHealth: 'DEGRADED', relevantMetrics: 'CRITICAL' },
  INCONCLUSIVE: { kubernetesHealth: 'HEALTHY', deploymentState: 'AVAILABLE', applicationHealth: 'UNKNOWN', relevantMetrics: 'UNKNOWN' },
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

function pad(value: number): string {
  return String(value).padStart(3, '0')
}

function nowIso(): string {
  return new Date().toISOString()
}

export const STORE_STORAGE_KEY = 'orbit_demo_store_v1'
export const USER_STORAGE_KEY = 'orbit_demo_user_v1'

function getSessionStorage(): Storage | null {
  try {
    if (typeof window !== 'undefined' && window.sessionStorage) {
      return window.sessionStorage
    }
  } catch {
    // Restricted or unavailable in environment
  }
  return null
}

function loadInitialStore(): MockStore {
  const storage = getSessionStorage()
  if (storage) {
    try {
      const serialized = storage.getItem(STORE_STORAGE_KEY)
      if (serialized) {
        const parsed = JSON.parse(serialized) as MockStore
        if (parsed?.projects && parsed?.services && parsed?.incidents && parsed?.audit) {
          return parsed
        }
      }
    } catch {
      // Fallback to fresh seed
    }
  }
  const initial = createMockStore()
  saveStore(initial)
  return initial
}

function saveStore(currentStore: MockStore): void {
  const storage = getSessionStorage()
  if (storage) {
    try {
      storage.setItem(STORE_STORAGE_KEY, JSON.stringify(currentStore))
    } catch {
      // Storage quota or restriction
    }
  }
}

function loadInitialUser(): User | null {
  const storage = getSessionStorage()
  if (storage) {
    try {
      const serialized = storage.getItem(USER_STORAGE_KEY)
      if (serialized) {
        return JSON.parse(serialized) as User
      }
    } catch {
      // Ignore
    }
  }
  return null
}

function saveUser(user: User | null): void {
  const storage = getSessionStorage()
  if (storage) {
    try {
      if (user) {
        storage.setItem(USER_STORAGE_KEY, JSON.stringify(user))
      } else {
        storage.removeItem(USER_STORAGE_KEY)
      }
    } catch {
      // Ignore
    }
  }
}

let store: MockStore = loadInitialStore()
let sessionUser: User | null = loadInitialUser()

export function getStoredUser(): User | null {
  return sessionUser ?? loadInitialUser()
}

export function clearSessionUser(): void {
  sessionUser = null
  saveUser(null)
}

export function resetDemoState(): MockStore {
  store = createMockStore()
  saveStore(store)
  return store
}

export function inferFailureType(description: string): string {
  const lower = description.toLowerCase()
  if (lower.includes('crash') || lower.includes('crashloop')) return 'CrashLoopBackOff'
  if (lower.includes('oom') || lower.includes('memory') || lower.includes('heap')) return 'OOMKilled'
  if (lower.includes('image') || lower.includes('pull')) return 'ImagePullBackOff'
  if (lower.includes('latency') || lower.includes('slow')) return 'HighLatency'
  return 'Under Investigation'
}

export function setMockActionPolicy(actionId: string, result: 'PASSED' | 'BLOCKED', reason: string): Action {
  const { action, record } = findAction(actionId)
  action.policy.result = result
  action.policy.reason = reason
  appendAudit(record, `Policy Evaluation ${result}`, reason)
  saveStore(store)
  return { ...action }
}

function requireSession(): User {
  if (!sessionUser) {
    sessionUser = loadInitialUser()
  }
  if (!sessionUser) {
    throw new ApiCallError('FORBIDDEN', 'Authentication required: log in and retry.')
  }
  return sessionUser
}

function findIncident(incidentId: string): MockIncidentRecord {
  const record = store.incidents.find((incident) => incident.id === incidentId)
  if (!record) throw new ApiCallError('NOT_FOUND', `Incident "${incidentId}" was not found.`)
  return record
}

function findService(serviceId: string): ServiceDetails {
  const service = store.services.find((entry) => entry.id === serviceId)
  if (!service) throw new ApiCallError('NOT_FOUND', `Service "${serviceId}" was not found.`)
  return service
}

function findProject(projectId: string): void {
  if (!store.projects.some((project) => project.id === projectId)) {
    throw new ApiCallError('NOT_FOUND', `Project "${projectId}" was not found.`)
  }
}

function findApproval(approvalId: string): { record: MockIncidentRecord; approval: Approval } {
  for (const record of store.incidents) {
    if (record.approval?.id === approvalId) {
      return { record, approval: record.approval }
    }
  }
  throw new ApiCallError('NOT_FOUND', `Approval "${approvalId}" was not found.`)
}

function findAction(actionId: string): { record: MockIncidentRecord; action: Action } {
  for (const record of store.incidents) {
    if (record.action?.id === actionId) {
      return { record, action: record.action }
    }
  }
  throw new ApiCallError('NOT_FOUND', `Action "${actionId}" was not found.`)
}

function appendAudit(record: MockIncidentRecord, label: string, detail?: string): void {
  const events = store.audit[record.id]
  events.push({ id: `audit-${events.length + 1}`, timestamp: nowIso(), label, detail })
}

function toSummary(record: MockIncidentRecord): IncidentSummary {
  return {
    id: record.id,
    serviceId: record.serviceId,
    serviceName: record.serviceName,
    namespace: record.namespace,
    failureType: record.failureType,
    source: record.source,
    status: record.status,
    createdAt: record.createdAt,
    outcome: record.outcome,
  }
}

function toIncident(record: MockIncidentRecord): Incident {
  return { ...toSummary(record), description: record.description, evidence: record.evidence, diagnosis: record.diagnosis, action: record.action, approval: record.approval, verification: record.verification }
}

function sortedByCreatedDesc<T extends { createdAt: string }>(items: T[]): T[] {
  return [...items].sort((a, b) => (a.createdAt < b.createdAt ? 1 : a.createdAt > b.createdAt ? -1 : 0))
}

function makeDiagnosis(record: MockIncidentRecord): Diagnosis {
  const detail = buildDiagnosisDetail(record)
  const diagnosis: Diagnosis = {
    diagnosisId: `diag-${pad(store.counters.diagnosis++)}`,
    incidentId: record.id,
    status: 'COMPLETED',
    diagnosis: detail,
  }
  record.diagnosis = diagnosis
  record.failureType = detail.category
  record.status = 'DIAGNOSED'
  record.outcome = undefined
  return diagnosis
}

function healService(serviceId: string, actionType: Action['type']): void {
  const service = store.services.find((entry) => entry.id === serviceId)
  if (!service || !service.deployment || !service.health) return
  const iso = nowIso()
  service.status = 'HEALTHY'
  service.health.restartsLastHour = 0
  service.health.lastScannedAt = iso
  if (actionType === 'ROLLBACK') {
    const goodImage = ROLLBACK_IMAGES[serviceId]
    if (goodImage) {
      service.deployment.previousRevision = service.deployment.revision
      service.deployment.image = goodImage
      service.deployment.revision += 1
    }
  } else if (actionType === 'SCALE') {
    service.deployment.replicas += 1
  }
  service.deployment.availableReplicas = service.deployment.replicas
  service.health.readyReplicas = service.deployment.replicas
  service.deployment.updatedAt = iso
}

export const mockApi: OrbitApi = {
  async getAiProviders() {
    requireSession()
    throw new ApiCallError('AI_AGENT_UNAVAILABLE', 'The conversational agent is disabled in explicit mock mode.')
  },

  async chatWithAgent() {
    requireSession()
    throw new ApiCallError('AI_AGENT_UNAVAILABLE', 'The conversational agent requires the live backend.')
  },

  async login(req) {
    await delay(READ_DELAY)
    if (req.username !== MOCK_CREDENTIALS.username || req.password !== MOCK_CREDENTIALS.password) {
      throw new ApiCallError('FORBIDDEN', 'Invalid username or password.')
    }
    sessionUser = { id: 'user-1', username: MOCK_CREDENTIALS.username, role: 'OPERATOR' }
    saveUser(sessionUser)
    return { user: sessionUser, session: { authenticated: true } }
  },

  async changeCredentials(req) {
    const actor = requireSession()
    await delay(WRITE_DELAY)
    if (!req.newUsername?.trim() || !req.newPassword || req.newPassword.trim().length < 5) {
      throw new ApiCallError('INVALID_PARAMETERS', 'New username required and password must be at least 5 characters.')
    }
    sessionUser = { ...actor, username: req.newUsername.trim() }
    saveUser(sessionUser)
    return { user: sessionUser, session: { authenticated: true, mustChangeCredentials: false } }
  },

  async createService(projectId, req) {
    requireSession()
    await delay(WRITE_DELAY)
    findProject(projectId)
    const name = req.name?.trim()
    if (!name) {
      throw new ApiCallError('INVALID_PARAMETERS', 'Service display name is required.')
    }
    if (store.services.some((service) => service.name === name)) {
      throw new ApiCallError('INVALID_REQUEST', `Service "${name}" already exists.`)
    }
    const target = targetsFor(projectId).find((candidate) => candidate.id === req.targetId)
    if (!target || !target.enabled) {
      throw new ApiCallError('TARGET_DISABLED', 'Select an enabled cluster target.')
    }
    const namespace = req.namespace?.trim()
    if (!namespace || !target.allowedNamespaces.includes(namespace)) {
      throw new ApiCallError('TARGET_NAMESPACE_DENIED', 'Namespace is not allowed by the target.')
    }
    if (!req.workloadName?.trim() || req.workloadKind !== 'Deployment'
      || !req.selector || Object.keys(req.selector).length === 0) {
      throw new ApiCallError('INVALID_PARAMETERS', 'Workload name, kind, and selector are required.')
    }
    const replicas = 1
    const now = nowIso()
    const service: ServiceDetails = {
      id: `svc-${store.services.length + 1}-${now}`,
      name,
      namespace,
      targetId: target.id,
      status: 'HEALTHY',
      source: 'SIMULATOR',
      observedAt: now,
      stale: false,
      reason: 'simulated mock runtime state',
      cpuPercent: 18,
      memoryUsageMb: 196,
      memoryLimitMb: 512,
      restartCount: 0,
      readyReplicas: replicas,
      desiredReplicas: replicas,
      projectId,
      workload: `Deployment / ${req.workloadName.trim()}`,
      deployment: {
        name: req.workloadName.trim(),
        image: null,
        revision: 1,
        previousRevision: null,
        replicas,
        availableReplicas: replicas,
        updatedAt: now,
      },
      health: { readyReplicas: replicas, restartsLastHour: 0, lastScannedAt: now },
    }
    store.services.push(service)
    saveStore(store)
    return { ...service }
  },

  async getClusterTargets(projectId) {
    requireSession()
    await delay(READ_DELAY)
    findProject(projectId)
    return { targets: targetsFor(projectId).map((target) => ({ ...target, allowedNamespaces: [...target.allowedNamespaces] })) }
  },

  async createClusterTarget(projectId, req) {
    requireSession()
    await delay(WRITE_DELAY)
    findProject(projectId)
    const target: ClusterTarget = {
      id: `target-${targetsFor(projectId).length + 1}`,
      name: req.name,
      contextName: req.contextName,
      credentialRef: req.credentialRef,
      allowedNamespaces: [...req.allowedNamespaces],
      enabled: true,
    }
    targetsFor(projectId).push(target)
    return { ...target }
  },

  async updateClusterTarget(projectId, targetId, req) {
    requireSession()
    await delay(WRITE_DELAY)
    findProject(projectId)
    const targets = targetsFor(projectId)
    const index = targets.findIndex((target) => target.id === targetId)
    if (index < 0) throw new ApiCallError('NOT_FOUND', 'Cluster target not found.')
    const updated: ClusterTarget = {
      id: targetId,
      name: req.name,
      contextName: req.contextName,
      credentialRef: req.credentialRef,
      allowedNamespaces: [...req.allowedNamespaces],
      enabled: req.enabled,
    }
    targets[index] = updated
    return { ...updated }
  },

  async injectFault(serviceId, req) {
    requireSession()
    await delay(WRITE_DELAY)
    const service = findService(serviceId)
    if (!service.health) {
      throw new ApiCallError('SERVICE_IDENTITY_UNAVAILABLE', 'Service health is unavailable.')
    }
    const faultType = req.faultType
    service.status = faultType === 'HIGH_LATENCY' ? 'DEGRADED' : 'UNHEALTHY'
    service.cpuPercent = faultType === 'HIGH_LATENCY' ? 94 : 76
    service.memoryUsageMb = faultType === 'PERSISTENT_OOM' || faultType === 'OOM_KILLED' ? 512 : 420
    service.restartCount = (service.restartCount ?? 0) + 3
    service.health.restartsLastHour += 3
    service.health.lastScannedAt = nowIso()

    const incidentId = `INC-${pad(store.counters.incident++)}`
    const record: MockIncidentRecord = {
      id: incidentId,
      serviceId: service.id,
      serviceName: service.name,
      namespace: service.namespace,
      failureType: faultType,
      source: 'OPERATOR',
      status: 'INVESTIGATING',
      createdAt: nowIso(),
      description: `Fault injection (${faultType}) triggered on service ${service.name}`,
      expectedVerificationOutcome: faultType === 'PERSISTENT_OOM' ? 'FAILED' : 'SUCCESS',
      evidence: null,
      diagnosis: null,
      action: null,
      approval: null,
      verification: null,
    }
    store.incidents.push(record)
    store.audit[incidentId] = []
    appendAudit(record, 'Incident Detected', `${faultType} injected into ${service.name}`)
    saveStore(store)

    return {
      incidentId,
      incidentNumber: incidentId,
      serviceId: service.id,
      faultType,
      serviceStatus: service.status,
    }
  },

  async getProjects() {
    requireSession()
    await delay(READ_DELAY)
    return { projects: store.projects.map((project) => ({ ...project })) }
  },

  async getServices(projectId) {
    requireSession()
    await delay(READ_DELAY)
    findProject(projectId)
    return {
      services: store.services
        .filter((service) => service.projectId === projectId)
        .map((service) => ({
          id: service.id,
          name: service.name,
          namespace: service.namespace,
          status: service.status,
          cpuPercent: service.cpuPercent ?? (service.status === 'HEALTHY' ? 24 : 82),
          memoryUsageMb: service.memoryUsageMb ?? (service.status === 'HEALTHY' ? 220 : 486),
          memoryLimitMb: service.memoryLimitMb ?? 512,
          restartCount: service.restartCount ?? service.health?.restartsLastHour ?? 0,
          readyReplicas: service.readyReplicas ?? service.health?.readyReplicas ?? 0,
          desiredReplicas: service.desiredReplicas ?? service.deployment?.replicas ?? 0,
          targetId: service.targetId ?? null,
          source: service.source ?? 'SIMULATOR',
          observedAt: service.observedAt ?? null,
          stale: service.stale ?? false,
          reason: service.reason ?? null,
        })),
    }
  },

  async getService(serviceId) {
    requireSession()
    await delay(READ_DELAY)
    const service = findService(serviceId)
    return {
      ...service,
      cpuPercent: service.cpuPercent ?? (service.status === 'HEALTHY' ? 24 : 82),
      memoryUsageMb: service.memoryUsageMb ?? (service.status === 'HEALTHY' ? 220 : 486),
      memoryLimitMb: service.memoryLimitMb ?? 512,
      restartCount: service.restartCount ?? service.health?.restartsLastHour ?? 0,
      readyReplicas: service.readyReplicas ?? service.health?.readyReplicas ?? 0,
      desiredReplicas: service.desiredReplicas ?? service.deployment?.replicas ?? 0,
      targetId: service.targetId ?? null,
      source: service.source ?? 'SIMULATOR',
      observedAt: service.observedAt ?? null,
      stale: service.stale ?? false,
      reason: service.reason ?? null,
      deployment: service.deployment ? { ...service.deployment } : null,
      health: service.health ? { ...service.health } : null,
    }
  },

  async getIncidents(projectId) {
    requireSession()
    await delay(READ_DELAY)
    findProject(projectId)
    const serviceIds = new Set(
      store.services.filter((service) => service.projectId === projectId).map((service) => service.id),
    )
    return {
      incidents: sortedByCreatedDesc(store.incidents.filter((incident) => serviceIds.has(incident.serviceId))).map(toSummary),
    }
  },

  async getIncident(incidentId) {
    requireSession()
    await delay(READ_DELAY)
    return toIncident(findIncident(incidentId))
  },

  async createIncident(req) {
    requireSession()
    await delay(WRITE_DELAY)
    findProject(req.projectId)
    const service = findService(req.serviceId)
    if (req.source !== 'OPERATOR' && req.source !== 'MONITORING') {
      throw new ApiCallError('INVALID_REQUEST', 'source must be OPERATOR or MONITORING.')
    }
    if (!req.description?.trim()) {
      throw new ApiCallError('INVALID_REQUEST', 'description is required.')
    }
    const incidentId = `INC-${pad(store.counters.incident++)}`
    const failureType = inferFailureType(req.description)
    const record: MockIncidentRecord = {
      id: incidentId,
      serviceId: service.id,
      serviceName: service.name,
      namespace: service.namespace,
      failureType,
      source: req.source,
      status: 'INVESTIGATING',
      createdAt: nowIso(),
      description: req.description.trim(),
      expectedVerificationOutcome: 'SUCCESS',
      evidence: null,
      diagnosis: null,
      action: null,
      approval: null,
      verification: null,
    }
    store.incidents.push(record)
    store.audit[incidentId] = []
    appendAudit(record, 'Incident Created', `${req.source} — ${service.name}: ${req.description.trim()}`)
    saveStore(store)
    return { incidentId, status: record.status }
  },

  async collectEvidence(incidentId, req) {
    requireSession()
    await delay(WRITE_DELAY)
    const record = findIncident(incidentId)
    if (req.serviceId !== record.serviceId) {
      throw new ApiCallError('INVALID_REQUEST', 'serviceId does not match this incident.')
    }
    if (!record.evidence) {
      const service = findService(record.serviceId)
      record.evidence = synthesizeEvidence(record, service)
      appendAudit(record, 'Evidence Collected', 'Kubernetes state, events, logs, metrics, deployment')
      saveStore(store)
    }
    return { incidentId, evidence: record.evidence as EvidenceBundle }
  },

  async requestDiagnosis(incidentId) {
    requireSession()
    await delay(DIAGNOSIS_DELAY)
    const record = findIncident(incidentId)
    if (!record.evidence) {
      throw new ApiCallError('INVALID_REQUEST', 'Evidence must be collected before diagnosis (evidence-grounded reasoning).')
    }
    const failedTerminal = record.status === 'FAILED' || record.status === 'INCONCLUSIVE'
    if (record.diagnosis && !failedTerminal) {
      throw new ApiCallError('INVALID_REQUEST', `Diagnosis already exists for incident ${record.id}.`)
    }
    if (record.diagnosis) {
      record.action = null
      record.approval = null
      record.verification = null
    }
    const diagnosis = makeDiagnosis(record)
    if (failedTerminal) {
      appendAudit(record, 'Re-diagnosis Completed', `${diagnosis.diagnosis.category} — confidence ${Math.round(diagnosis.diagnosis.confidence * 100)}% (previous action cleared)`)
    } else {
      appendAudit(record, 'Diagnosis Created', `${diagnosis.diagnosis.category} — confidence ${Math.round(diagnosis.diagnosis.confidence * 100)}%`)
    }
    saveStore(store)
    return diagnosis
  },

  async generateRecommendation(incidentId) {
    requireSession()
    await delay(WRITE_DELAY)
    const record = findIncident(incidentId)
    if (!record.diagnosis) {
      throw new ApiCallError('INVALID_REQUEST', 'A diagnosis is required before a recommendation can be generated.')
    }
    if (record.action) {
      throw new ApiCallError('INVALID_REQUEST', 'This incident already has an action; re-diagnose to clear the failed workflow first.')
    }
    const template = buildRecommendation(record.diagnosis.diagnosis.category)
    const timestamp = nowIso()
    const action: Action = {
      id: `action-${pad(store.counters.action++)}`,
      incidentId: record.id,
      type: template.type,
      targetServiceId: record.serviceId,
      riskLevel: template.riskLevel,
      approvalRequired: true,
      reason: template.reason,
      state: 'PENDING_APPROVAL',
      policy: buildPolicy(template.riskLevel, template.policyReason),
      expectedVerification: template.expectedVerification,
      createdAt: timestamp,
      updatedAt: timestamp,
    }
    record.action = action
    record.approval = {
      id: `approval-${pad(store.counters.approval++)}`,
      actionId: action.id,
      incidentId: record.id,
      status: 'PENDING',
      requestedAt: timestamp,
    }
    record.status = 'PENDING_APPROVAL'
    record.outcome = undefined
    appendAudit(record, 'Recommendation Created', `${action.type} target ${action.targetServiceId} — risk ${action.riskLevel}`)
    appendAudit(record, 'Policy Evaluated', `PASSED — ${action.policy.reason}`)
    appendAudit(record, 'Approval Requested', 'Waiting for human approval')
    saveStore(store)
    return toRecommendationResponse(action)
  },

  async getAction(actionId) {
    requireSession()
    await delay(READ_DELAY)
    const { action } = findAction(actionId)
    return { ...action }
  },

  async executeAction(actionId) {
    const actor = requireSession()
    const { record, action } = findAction(actionId)
    if (!ALLOWED_ACTIONS.includes(action.type)) {
      throw new ApiCallError('ACTION_NOT_ALLOWED', `${action.type} is not on the Phase 1 allow-list.`)
    }
    if (action.policy.result === 'BLOCKED') {
      throw new ApiCallError('ACTION_NOT_ALLOWED', 'Policy blocked this action.')
    }
    if (action.approvalRequired && record.approval?.status !== 'APPROVED') {
      throw new ApiCallError('APPROVAL_REQUIRED', 'Human approval is required before execution.')
    }
    if (action.state !== 'APPROVED' || record.status !== 'APPROVED') {
      throw new ApiCallError('INVALID_REQUEST', `Action cannot be executed from state ${action.state}.`)
    }
    action.state = 'EXECUTING'
    action.updatedAt = nowIso()
    record.status = 'EXECUTING'
    appendAudit(record, 'Action Started', `${action.type} ${action.targetServiceId} — requested by ${actor.username}`)
    await delay(EXECUTE_DELAY)
    action.state = 'EXECUTED'
    action.updatedAt = nowIso()
    record.status = 'EXECUTED'
    appendAudit(record, 'Action Executed', `Execution SUCCESS — ${action.type} ${action.targetServiceId} (recovery pending verification)`)
    saveStore(store)
    return { ...action }
  },

  async getPendingApprovals() {
    requireSession()
    await delay(READ_DELAY)
    const approvals = store.incidents
      .filter((incident) => incident.approval?.status === 'PENDING')
      .map((incident) => ({ ...incident.approval as Approval }))
      .sort((a, b) => (a.requestedAt > b.requestedAt ? 1 : -1))
    return { approvals }
  },

  async approve(approvalId, req) {
    const actor = requireSession()
    await delay(WRITE_DELAY)
    const { record, approval } = findApproval(approvalId)
    if (approval.status !== 'PENDING') {
      throw new ApiCallError('INVALID_REQUEST', `Approval is already ${approval.status}.`)
    }
    if (record.action?.policy.result === 'BLOCKED') {
      throw new ApiCallError('ACTION_NOT_ALLOWED', 'Cannot approve: policy blocked this action.')
    }
    const comment = req.comment?.trim()
    approval.status = 'APPROVED'
    approval.decidedBy = actor.username
    approval.decidedAt = nowIso()
    approval.comment = comment || undefined
    if (record.action) {
      record.action.state = 'APPROVED'
      record.action.updatedAt = approval.decidedAt
    }
    record.status = 'APPROVED'
    appendAudit(record, 'Approval Granted', comment ? `Approved by ${actor.username}: ${comment}` : `Approved by ${actor.username}`)
    saveStore(store)
    return { ...approval }
  },

  async reject(approvalId, req) {
    const actor = requireSession()
    await delay(WRITE_DELAY)
    const { record, approval } = findApproval(approvalId)
    if (approval.status !== 'PENDING') {
      throw new ApiCallError('INVALID_REQUEST', `Approval is already ${approval.status}.`)
    }
    const comment = req.comment?.trim()
    approval.status = 'REJECTED'
    approval.decidedBy = actor.username
    approval.decidedAt = nowIso()
    approval.comment = comment || undefined
    if (record.action) {
      record.action.state = 'REJECTED'
      record.action.updatedAt = approval.decidedAt
    }
    record.status = 'REJECTED'
    record.outcome = 'Action rejected by the operator — workflow stopped before execution.'
    appendAudit(record, 'Approval Rejected', comment ? `Rejected by ${actor.username}: ${comment}` : `Rejected by ${actor.username}`)
    saveStore(store)
    return { ...approval }
  },

  async verifyAction(actionId, req) {
    requireSession()
    const { record, action } = findAction(actionId)
    if (action.state !== 'EXECUTED' || record.status !== 'EXECUTED') {
      throw new ApiCallError('INVALID_REQUEST', 'Verification requires an executed action.')
    }
    const startedAt = nowIso()
    record.status = 'VERIFYING'
    appendAudit(record, 'Verification Started', 'Collecting fresh post-action evidence')
    await delay(VERIFY_DELAY)

    const requested = req?.verifyMode
    const outcome: VerificationStatus =
      requested === 'SIMULATE_FAILED'
        ? 'FAILED'
        : requested === 'SIMULATE_INCONCLUSIVE'
          ? 'INCONCLUSIVE'
          : record.expectedVerificationOutcome
    const checks = CHECKS_BY_OUTCOME[outcome]
    record.verification = {
      verificationId: `verify-${pad(store.counters.verification++)}`,
      actionId: action.id,
      status: outcome,
      checks,
      startedAt,
      completedAt: nowIso(),
    }

    if (outcome === 'SUCCESS') {
      action.state = 'VERIFIED'
      action.updatedAt = record.verification.completedAt
      record.status = 'RESOLVED'
      record.outcome = 'Recovery verified — service returned to healthy state.'
      healService(record.serviceId, action.type)
      appendAudit(record, 'Verification Completed', 'SUCCESS — all checks passed')
      appendAudit(record, 'Recovery Verified', 'Closed loop: recovery confirmed with fresh evidence')
    } else if (outcome === 'FAILED') {
      action.state = 'EXECUTED'
      record.status = 'FAILED'
      record.outcome = 'Verification failed: recovery not confirmed — see verification checks.'
      appendAudit(record, 'Verification Completed', 'FAILED — application health DEGRADED, relevant metrics CRITICAL')
    } else {
      action.state = 'INCONCLUSIVE'
      record.status = 'INCONCLUSIVE'
      record.outcome = 'Verification inconclusive: recovery could not be confirmed.'
      appendAudit(record, 'Verification Completed', 'INCONCLUSIVE — recovery could not be confirmed')
    }

    saveStore(store)
    return { verificationId: record.verification.verificationId, status: outcome, checks }
  },

  async getIncidentAudit(incidentId) {
    requireSession()
    await delay(READ_DELAY)
    findIncident(incidentId)
    const events: AuditEvent[] = (store.audit[incidentId] ?? []).map((event) => ({ ...event }))
    return { events }
  },

  async getEvaluationResults() {
    requireSession()
    await delay(READ_DELAY)
    return createEvaluationSnapshot()
  },

  async runEvaluationBenchmark() {
    requireSession()
    // Mirrors a full standalone benchmark execution in the browser mock.
    await delay(EXECUTE_DELAY * 3)
    return createEvaluationSnapshot(new Date().toISOString())
  },
}
