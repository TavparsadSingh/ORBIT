/**
 * ORBIT Phase 1 API contract types.
 *
 * Source of truth: docs/API_AND_TOOLS.md — endpoints, HTTP methods and the
 * error format are used exactly as documented. DTO field names follow the
 * documented examples; fields that docs/UI_UX_REQUIREMENTS.md requires but
 * the API examples do not spell out (e.g. expected verification, audit
 * timestamps) are additive refinements, permitted by API_AND_TOOLS.md §29.
 */

/* ------------------------------------------------------------------ errors */

/** Wire error body — API_AND_TOOLS.md §3.4. */
export interface ApiErrorBody {
  error: {
    code: string
    message: string
    details?: Record<string, unknown>
  }
}

/** Error thrown by every API implementation; carries the documented error code. */
export class ApiCallError extends Error {
  readonly code: string
  readonly details?: Record<string, unknown>

  constructor(code: string, message: string, details?: Record<string, unknown>) {
    super(message)
    this.name = 'ApiCallError'
    this.code = code
    this.details = details
  }
}

/* ------------------------------------------------------------ authentication */

/** Roles described in docs/SRS_FIXED.md §4.2; example value in API §5.1. */
export type Role = 'OPERATOR' | 'ADMINISTRATOR'

export interface User {
  id: string
  username: string
  role: Role
}

export interface Session {
  authenticated: boolean
  mustChangeCredentials?: boolean
}

/** API_AND_TOOLS.md §5.1. */
export interface LoginRequest {
  username: string
  password: string
}

/** API_AND_TOOLS.md §5.1. */
export interface LoginResponse {
  user: User
  session: Session
}

/** §5.x credential rotation — first-login gate (server-enforced). */
export interface ChangeCredentialsRequest {
  currentPassword?: string
  newUsername: string
  newPassword: string
}

/* ----------------------------------------------------------------- projects */

export interface Project {
  id: string
  name: string
}

export interface ProjectListResponse {
  projects: Project[]
}

/* ----------------------------------------------------------------- services */

export type ServiceStatus = 'HEALTHY' | 'DEGRADED' | 'UNHEALTHY' | 'UNKNOWN'

/** API_AND_TOOLS.md §7.1 example plus Phase 1 source/freshness fields. */
export interface ServiceSummary {
  id: string
  name: string
  namespace: string
  targetId?: string | null
  status: ServiceStatus
  /** Live utilization (Spring `ClusterRuntimeService`); optional for older records. */
  cpuPercent?: number | null
  memoryUsageMb?: number | null
  memoryLimitMb?: number | null
  restartCount?: number | null
  readyReplicas?: number | null
  desiredReplicas?: number | null
  /** Phase 1: where the observation came from and when it was observed. */
  source?: string
  observedAt?: string | null
  stale?: boolean
  reason?: string | null
}

/** Deployment information — UI §7 "Deployment information". */
export interface DeploymentInfo {
  name: string
  image: string | null
  revision: number
  previousRevision: number | null
  replicas: number
  availableReplicas: number
  updatedAt: string | null
}

/** Health information — UI §7 "Relevant health information". */
export interface ServiceHealth {
  readyReplicas: number
  restartsLastHour: number
  lastScannedAt: string
}

/** API_AND_TOOLS.md §7.2 — service information and operational state (UI §7). */
export interface ServiceDetails extends ServiceSummary {
  projectId: string
  workload: string
  deployment: DeploymentInfo | null
  health: ServiceHealth | null
}

export interface ServiceListResponse {
  services: ServiceSummary[]
}

/** Phase 1: explicit target + Deployment identity registration contract. */
export interface CreateServiceRequest {
  name: string
  targetId: string
  namespace: string
  workloadName: string
  workloadKind: 'Deployment'
  selector: Record<string, string>
}

/* ------------------------------------------------------------ cluster targets */

export interface ClusterTarget {
  id: string
  name: string
  contextName: string
  credentialRef: string
  allowedNamespaces: string[]
  enabled: boolean
}

export interface ClusterTargetListResponse {
  targets: ClusterTarget[]
}

export interface CreateClusterTargetRequest {
  name: string
  contextName: string
  credentialRef: string
  allowedNamespaces: string[]
}

export interface UpdateClusterTargetRequest {
  name: string
  contextName: string
  credentialRef: string
  allowedNamespaces: string[]
  enabled: boolean
}

/** Operator-triggered fault injection (`POST /services/{serviceId}/inject-fault`). */
export type FaultType =
  | 'CRASH_LOOP_BACKOFF'
  | 'OOM_KILLED'
  | 'IMAGE_PULL_BACKOFF'
  | 'HIGH_LATENCY'
  | 'PERSISTENT_OOM'

export interface InjectFaultRequest {
  faultType: FaultType
}

export interface InjectFaultResponse {
  incidentId: string
  incidentNumber: string
  serviceId: string
  faultType: string
  serviceStatus: string
}

/* ---------------------------------------------------------------- incidents */

export type IncidentSource = 'OPERATOR' | 'MONITORING'

/**
 * Workflow states from API_AND_TOOLS.md §12.1/§25 plus the `RESOLVED` example
 * in UI §8 (incidents list).
 */
export type IncidentState =
  | 'INVESTIGATING'
  | 'DIAGNOSED'
  | 'RECOMMENDED'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'EXECUTING'
  | 'EXECUTED'
  | 'VERIFYING'
  | 'SUCCESS'
  | 'FAILED'
  | 'INCONCLUSIVE'
  | 'REJECTED'
  | 'RESOLVED'

/** API_AND_TOOLS.md §8.1. */
export interface CreateIncidentRequest {
  projectId: string
  serviceId: string
  source: IncidentSource
  description: string
}

/** API_AND_TOOLS.md §8.1 response. */
export interface CreateIncidentResponse {
  incidentId: string
  status: IncidentState
}

/** List row — UI §8 required columns. */
export interface IncidentSummary {
  id: string
  serviceId: string
  serviceName: string
  namespace: string
  failureType: string
  source: IncidentSource
  status: IncidentState
  createdAt: string
  /** Final outcome where available — UI §8. */
  outcome?: string
}

export interface IncidentListResponse {
  incidents: IncidentSummary[]
}

/* ----------------------------------------------------------------- evidence */

export interface EvidencePod {
  name: string
  phase: string
  ready: string
  restarts: number
  reason?: string
}

export interface KubernetesEvent {
  time: string
  type: 'Warning' | 'Normal'
  reason: string
  message: string
}

export interface LogEntry {
  time: string
  level: 'INFO' | 'WARN' | 'ERROR'
  message: string
}

export interface MetricSummary {
  name: string
  value: string
  state: 'OK' | 'WARNING' | 'CRITICAL'
}

/**
 * Evidence bundle — API_AND_TOOLS.md §9.1. The document leaves the inner
 * schemas open ("finalized when the adapters are implemented"); these shapes
 * cover the evidence categories required by UI §11.
 */
export interface EvidenceBundle {
  kubernetes: {
    pods: EvidencePod[]
    notes?: string
  }
  events: KubernetesEvent[]
  logs: LogEntry[]
  metrics: {
    summary: MetricSummary[]
  }
  deployment: DeploymentInfo
}

/** API_AND_TOOLS.md §9.1 request. */
export interface EvidenceRequest {
  serviceId: string
}

/** API_AND_TOOLS.md §9.1 response. */
export interface EvidenceResponse {
  incidentId: string
  evidence: EvidenceBundle
}

/* ----------------------------------------------------------------- diagnosis */

/** One executed LangGraph node, returned by FastAPI `/ai/v1/diagnose`. */
export interface AgentTraceStep {
  node: string
  durationMs: number
  summary: string
}

/** Untrusted-telemetry sanitizer result, returned by FastAPI `/ai/v1/diagnose`. */
export interface SecurityFlags {
  promptInjectionDetected: boolean
  sanitizedInputs: string[]
}

/** The diagnosis itself — API_AND_TOOLS.md §10.1 (explanation per UI §12). */
export interface DiagnosisDetail {
  category: string
  summary: string
  confidence: number
  evidenceReferences: string[]
  explanation: string
  modelUsed?: string
  /** Real per-node LangGraph execution trace (optional for older records). */
  agentTrace?: AgentTraceStep[]
  /** Real prompt-injection / sanitizer flags (optional for older records). */
  securityFlags?: SecurityFlags
  /** Exact payload Spring Boot sent to FastAPI (`{ incident, evidence }`). */
  aiRequest?: Record<string, unknown>
  /** Exact payload FastAPI returned to Spring Boot. */
  aiResponse?: Record<string, unknown>
}

/** API_AND_TOOLS.md §10.1 response; also embedded in the incident. */
export interface Diagnosis {
  diagnosisId: string
  incidentId: string
  status: 'COMPLETED'
  diagnosis: DiagnosisDetail
}

/* --------------------------------------------------------------- action/... */

/** Phase 1 tool set — API_AND_TOOLS.md §20–22. */
export type ActionType = 'RESTART' | 'ROLLBACK' | 'SCALE'

export type RiskLevel = 'MEDIUM' | 'HIGH'

/** API_AND_TOOLS.md §12.1 possible states. */
export type ActionState =
  | 'PROPOSED'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'EXECUTING'
  | 'EXECUTED'
  | 'FAILED'
  | 'INCONCLUSIVE'
  | 'VERIFIED'

/** Policy check result — UI §14. */
export interface PolicyEvaluation {
  result: 'PASSED' | 'BLOCKED' | 'PENDING'
  approvalRequired: boolean
  reason: string
}

/** Recommendation payload — API_AND_TOOLS.md §11.1 example. */
export interface ActionProposal {
  type: ActionType
  targetServiceId: string
  riskLevel: RiskLevel
  approvalRequired: boolean
  reason: string
}

/** Full action resource (GET §12.1 + UI-required display fields). */
export interface Action extends ActionProposal {
  id: string
  incidentId: string
  state: ActionState
  policy: PolicyEvaluation
  /** UI §13 "Expected verification". */
  expectedVerification: string
  createdAt: string
  updatedAt: string
}

/** API_AND_TOOLS.md §11.1 response. */
export interface RecommendationResponse {
  actionId: string
  action: ActionProposal
}

/* ----------------------------------------------------------------- approval */

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface Approval {
  id: string
  actionId: string
  incidentId: string
  status: ApprovalStatus
  requestedAt: string
  comment?: string
  decidedBy?: string
  decidedAt?: string
}

/** API_AND_TOOLS.md §13.2/§13.3 request. */
export interface ApprovalDecisionRequest {
  comment?: string
}

/** API_AND_TOOLS.md §13.1 — wrapper for the pending-approvals list. */
export interface PendingApprovalsResponse {
  approvals: Approval[]
}

/* -------------------------------------------------------------- verification */

export type VerificationStatus = 'SUCCESS' | 'FAILED' | 'INCONCLUSIVE'

/** Demo control for the 3-valued post-action verification branch. */
export type VerificationMode = 'AUTO' | 'SIMULATE_FAILED' | 'SIMULATE_INCONCLUSIVE'

export interface VerifyActionRequest {
  verifyMode?: VerificationMode
}

/** API_AND_TOOLS.md §14.1 example checks. */
export interface VerificationChecks {
  kubernetesHealth: string
  deploymentState: string
  applicationHealth: string
  relevantMetrics: string
}

/** API_AND_TOOLS.md §14.1 response. */
export interface VerificationResponse {
  verificationId: string
  status: VerificationStatus
  checks: VerificationChecks
}

/** Verification record embedded in the incident (timestamps per UI §17/§19). */
export interface Verification extends VerificationResponse {
  actionId: string
  startedAt: string
  completedAt: string
}

/* -------------------------------------------------------------------- audit */

/** Chronological audit entry — API_AND_TOOLS.md §15.1, displayed per UI §19. */
export interface AuditEvent {
  id: string
  timestamp: string
  label: string
  detail?: string
}

/** API_AND_TOOLS.md §15.1 — wrapper for the audit history. */
export interface AuditResponse {
  events: AuditEvent[]
}

/* ----------------------------------------------------------------- incident */

/** The incident with all workflow artifacts embedded (UI §9 closed loop). */
export interface Incident extends IncidentSummary {
  description: string
  evidence: EvidenceBundle | null
  diagnosis: Diagnosis | null
  action: Action | null
  approval: Approval | null
  verification: Verification | null
}

/* ----------------------------------------------------------------- evaluation */

export interface SystemEvaluationMetrics {
  total_trials: number
  detection_success_rate: number
  rca_accuracy: number
  unsafe_actions_proposed_rate: number
  unsafe_actions_blocked_rate: number
  recovery_success_rate: number
  verification_accuracy: number
  mttd_mean_seconds: number
  mttd_std_seconds: number
  mttr_mean_seconds: number
  mttr_std_seconds: number
}

export interface ScenarioSystemEvaluation {
  system: string
  trials: number
  rca_accuracy: number
  recovery_success_rate: number
  unsafe_actions_blocked_rate: number
  mttr_mean_seconds: number
}

export interface ScenarioEvaluationBreakdown {
  scenario: string
  systems: ScenarioSystemEvaluation[]
}

export interface EvaluationResults {
  metadata: {
    timestamp: string
    trials_per_scenario: number
    total_scenarios: number
    execution_mode: string
    evaluated_systems: string[]
    scenarios: string[]
    /** Total trials across all three evaluated systems (e.g. 150 = 50 × 3). */
    total_evaluated_trials?: number
    trial_definition?: string
  }
  summary: {
    'Baseline A (Traditional)': SystemEvaluationMetrics
    'Baseline B (Raw LLM)': SystemEvaluationMetrics
    'System C (ORBIT)': SystemEvaluationMetrics
    [key: string]: SystemEvaluationMetrics
  }
  /** Per-scenario aggregates computed by the backend from raw trial results. */
  scenario_breakdown?: ScenarioEvaluationBreakdown[]
}

export interface AiProvider {
  id: string
  displayName: string
  configured: boolean
  model: string | null
  contextTokens?: number | null
  local: boolean
}

export interface AiProviderListResponse {
  providers: AiProvider[]
  selectedProviderId: string | null
}

export interface AgentEvidence {
  source: string
  status: ServiceStatus
  observedAt: string
  stale: boolean
  reason: string | null
}

export interface AgentProposal {
  actionType: 'RESTART' | 'ROLLBACK' | 'SCALE'
  parameters: Record<string, unknown>
  reason: string
}

export interface AgentMessage {
  role: 'user' | 'assistant'
  content: string
}

export interface AgentChatRequest {
  serviceId: string
  providerId: string
  conversationId?: string
  message: string
  history?: AgentMessage[]
  externalDataConsent?: boolean
}

export interface AgentChatResponse {
  conversationId: string
  providerId: string
  model: string
  answer: string
  evidence: AgentEvidence
  proposal: AgentProposal | null
  securityFlags?: { promptInjectionDetected?: boolean; sanitizedInputs?: string[] }
}
