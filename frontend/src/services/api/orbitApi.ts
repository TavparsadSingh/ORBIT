import type {
  Action,
  AgentChatRequest,
  AgentChatResponse,
  AiProviderListResponse,
  Approval,
  ApprovalDecisionRequest,
  AuditResponse,
  ChangeCredentialsRequest,
  ClusterTarget,
  ClusterTargetListResponse,
  CreateClusterTargetRequest,
  CreateIncidentRequest,
  CreateIncidentResponse,
  CreateServiceRequest,
  Diagnosis,
  EvaluationResults,
  EvidenceRequest,
  EvidenceResponse,
  Incident,
  IncidentListResponse,
  InjectFaultRequest,
  InjectFaultResponse,
  LoginRequest,
  LoginResponse,
  PendingApprovalsResponse,
  ProjectListResponse,
  RecommendationResponse,
  ServiceDetails,
  ServiceListResponse,
  UpdateClusterTargetRequest,
  VerificationResponse,
  VerifyActionRequest,
} from './types'

/**
 * The ORBIT API abstraction every component consumes.
 *
 * Signatures mirror docs/API_AND_TOOLS.md exactly; the UI never talks HTTP
 * directly. Two implementations exist: `httpApi` (real backend) and `mockApi`
 * (in-browser, same contract) — selected by `VITE_USE_MOCK` in ./index.ts.
 */
export interface OrbitApi {
  /** Provider metadata only; credentials are never returned to the browser. */
  getAiProviders(): Promise<AiProviderListResponse>
  /** Read-only chat grounded in fresh live Kubernetes evidence. */
  chatWithAgent(req: AgentChatRequest): Promise<AgentChatResponse>
  /** §5.1 POST /auth/login */
  login(req: LoginRequest): Promise<LoginResponse>
  /** POST /auth/change-credentials — first-login rotation gate. */
  changeCredentials(req: ChangeCredentialsRequest): Promise<LoginResponse>
  /** §6.1 GET /projects */
  getProjects(): Promise<ProjectListResponse>
  /** §7.1 GET /projects/{projectId}/services */
  getServices(projectId: string): Promise<ServiceListResponse>
  /** POST /projects/{projectId}/services — register a fully identified workload. */
  createService(projectId: string, req: CreateServiceRequest): Promise<ServiceDetails>
  /** Phase 1: project-scoped cluster targets. */
  getClusterTargets(projectId: string): Promise<ClusterTargetListResponse>
  createClusterTarget(projectId: string, req: CreateClusterTargetRequest): Promise<ClusterTarget>
  updateClusterTarget(projectId: string, targetId: string, req: UpdateClusterTargetRequest): Promise<ClusterTarget>
  /** POST /services/{serviceId}/inject-fault — demo telemetry fault. */
  injectFault(serviceId: string, req: InjectFaultRequest): Promise<InjectFaultResponse>
  /** §7.2 GET /services/{serviceId} */
  getService(serviceId: string): Promise<ServiceDetails>
  /** §8.3 GET /projects/{projectId}/incidents */
  getIncidents(projectId: string): Promise<IncidentListResponse>
  /** §8.2 GET /incidents/{incidentId} */
  getIncident(incidentId: string): Promise<Incident>
  /** §8.1 POST /incidents */
  createIncident(req: CreateIncidentRequest): Promise<CreateIncidentResponse>
  /** §9.1 POST /incidents/{incidentId}/evidence */
  collectEvidence(incidentId: string, req: EvidenceRequest): Promise<EvidenceResponse>
  /** §10.1 POST /incidents/{incidentId}/diagnosis */
  requestDiagnosis(incidentId: string): Promise<Diagnosis>
  /** §11.1 POST /incidents/{incidentId}/recommendation */
  generateRecommendation(incidentId: string): Promise<RecommendationResponse>
  /** §12.1 GET /actions/{actionId} */
  getAction(actionId: string): Promise<Action>
  /** §12.2 POST /actions/{actionId}/execute */
  executeAction(actionId: string): Promise<Action>
  /** §13.1 GET /approvals/pending */
  getPendingApprovals(): Promise<PendingApprovalsResponse>
  /** §13.2 POST /approvals/{approvalId}/approve */
  approve(approvalId: string, req: ApprovalDecisionRequest): Promise<Approval>
  /** §13.3 POST /approvals/{approvalId}/reject */
  reject(approvalId: string, req: ApprovalDecisionRequest): Promise<Approval>
  /** §14.1 POST /actions/{actionId}/verify */
  verifyAction(actionId: string, req?: VerifyActionRequest): Promise<VerificationResponse>
  /** §15.1 GET /incidents/{incidentId}/audit */
  getIncidentAudit(incidentId: string): Promise<AuditResponse>
  /** GET /evaluation/results — Phase 2/3 empirical benchmark results */
  getEvaluationResults(): Promise<EvaluationResults>
  /** POST /evaluation/run — trigger live benchmark re-run */
  runEvaluationBenchmark(): Promise<EvaluationResults>
}
