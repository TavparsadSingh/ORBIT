import { env } from '../../config/env'
import type { OrbitApi } from './orbitApi'
import { ApiCallError } from './types'

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const response = await fetch(`${env.apiBaseUrl}${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
    credentials: 'include',
    body: body === undefined ? undefined : JSON.stringify(body),
  })

  if (!response.ok) {
    let code = `HTTP_${response.status}`
    let message = response.statusText || 'Request failed'
    let details: Record<string, unknown> | undefined
    try {
      const parsed = (await response.json()) as {
        error?: { code?: string; message?: string; details?: Record<string, unknown> }
      }
      if (parsed.error) {
        code = parsed.error.code ?? code
        message = parsed.error.message ?? message
        details = parsed.error.details
      }
    } catch {
      // Non-JSON error body — keep the HTTP-level code and status text.
    }
    throw new ApiCallError(code, message, details)
  }

  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

/** Real backend implementation — every path mirrors docs/API_AND_TOOLS.md. */
export const httpApi: OrbitApi = {
  getAiProviders: () => request('GET', '/ai/providers'),
  chatWithAgent: (req) => request('POST', '/agent/chat', req),
  login: (req) => request('POST', '/auth/login', req),
  changeCredentials: (req) => request('POST', '/auth/change-credentials', req),
  getProjects: () => request('GET', '/projects'),
  getServices: (projectId) => request('GET', `/projects/${encodeURIComponent(projectId)}/services`),
  createService: (projectId, req) =>
    request('POST', `/projects/${encodeURIComponent(projectId)}/services`, req),
  getClusterTargets: (projectId) =>
    request('GET', `/projects/${encodeURIComponent(projectId)}/cluster-targets`),
  createClusterTarget: (projectId, req) =>
    request('POST', `/projects/${encodeURIComponent(projectId)}/cluster-targets`, req),
  updateClusterTarget: (projectId, targetId, req) =>
    request('PUT', `/projects/${encodeURIComponent(projectId)}/cluster-targets/${encodeURIComponent(targetId)}`, req),
  injectFault: (serviceId, req) =>
    request('POST', `/services/${encodeURIComponent(serviceId)}/inject-fault`, req),
  getService: (serviceId) => request('GET', `/services/${encodeURIComponent(serviceId)}`),
  getIncidents: (projectId) => request('GET', `/projects/${encodeURIComponent(projectId)}/incidents`),
  getIncident: (incidentId) => request('GET', `/incidents/${encodeURIComponent(incidentId)}`),
  createIncident: (req) => request('POST', '/incidents', req),
  collectEvidence: (incidentId, req) =>
    request('POST', `/incidents/${encodeURIComponent(incidentId)}/evidence`, req),
  requestDiagnosis: (incidentId) => request('POST', `/incidents/${encodeURIComponent(incidentId)}/diagnosis`),
  generateRecommendation: (incidentId) =>
    request('POST', `/incidents/${encodeURIComponent(incidentId)}/recommendation`),
  getAction: (actionId) => request('GET', `/actions/${encodeURIComponent(actionId)}`),
  executeAction: (actionId) => request('POST', `/actions/${encodeURIComponent(actionId)}/execute`),
  getPendingApprovals: () => request('GET', '/approvals/pending'),
  approve: (approvalId, req) =>
    request('POST', `/approvals/${encodeURIComponent(approvalId)}/approve`, req),
  reject: (approvalId, req) =>
    request('POST', `/approvals/${encodeURIComponent(approvalId)}/reject`, req),
  verifyAction: (actionId, req) =>
    request('POST', `/actions/${encodeURIComponent(actionId)}/verify`, req),
  getIncidentAudit: (incidentId) => request('GET', `/incidents/${encodeURIComponent(incidentId)}/audit`),
  getEvaluationResults: () => request('GET', '/evaluation/results'),
  runEvaluationBenchmark: () => request('POST', '/evaluation/run'),
}
