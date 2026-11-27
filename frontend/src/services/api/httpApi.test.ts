// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { env } from '../../config/env'
import { httpApi } from './httpApi'
import { ApiCallError } from './types'

function mockResponse(body: unknown, init: { ok?: boolean; status?: number; statusText?: string } = {}) {
  return {
    ok: init.ok ?? true,
    status: init.status ?? 200,
    statusText: init.statusText ?? 'OK',
    json: async () => body,
  } as unknown as Response
}

const fetchMock = vi.fn()

function installFetch(response: Response): void {
  fetchMock.mockResolvedValue(response)
  vi.stubGlobal('fetch', fetchMock)
}

function lastRequest(): { url: string; init: RequestInit } {
  const call = fetchMock.mock.calls[fetchMock.mock.calls.length - 1] as [string, RequestInit]
  return { url: call[0], init: call[1] }
}

afterEach(() => {
  fetchMock.mockReset()
  vi.unstubAllGlobals()
})

describe('httpApi contract', () => {
  it('loads only server-configured AI provider metadata', async () => {
    installFetch(mockResponse({
      providers: [{ id: 'ollama', displayName: 'Local Ollama', configured: true, model: 'qwen-local', local: true }],
      selectedProviderId: 'ollama',
    }))

    const result = await httpApi.getAiProviders()
    const { url, init } = lastRequest()

    expect(url).toBe(`${env.apiBaseUrl}/ai/providers`)
    expect(init.method).toBe('GET')
    expect(result.providers[0].id).toBe('ollama')
  })

  it('posts read-only agent chat with explicit external evidence consent', async () => {
    installFetch(mockResponse({
      conversationId: 'conv-1', providerId: 'openai-compatible', model: 'api-model', answer: 'Observed rollout is degraded.',
      evidence: { source: 'KUBERNETES', status: 'DEGRADED', observedAt: '2026-11-28T00:00:00Z', stale: false, reason: null },
      proposal: null,
    }))
    const req = {
      serviceId: 'service-uuid', providerId: 'openai-compatible', message: 'Explain the rollout.',
      history: [], externalDataConsent: true,
    }

    const result = await httpApi.chatWithAgent(req)
    const { url, init } = lastRequest()

    expect(url).toBe(`${env.apiBaseUrl}/agent/chat`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(String(init.body))).toEqual(req)
    expect(result.evidence.source).toBe('KUBERNETES')
  })

  it('login posts to /auth/login with session cookies enabled', async () => {
    installFetch(mockResponse({ user: { id: 'u1', username: 'operator', role: 'OPERATOR' }, session: { authenticated: true } }))

    const result = await httpApi.login({ username: 'operator', password: 'orbit' })
    const { url, init } = lastRequest()

    expect(result.user.username).toBe('operator')
    expect(url).toBe(`${env.apiBaseUrl}/auth/login`)
    expect(init.method).toBe('POST')
    expect(init.credentials).toBe('include')
    expect(init.headers).toEqual({ 'Content-Type': 'application/json', Accept: 'application/json' })
    expect(JSON.parse(String(init.body))).toEqual({ username: 'operator', password: 'orbit' })
  })

  it('changeCredentials posts the rotation payload to /auth/change-credentials', async () => {
    installFetch(mockResponse({ user: { id: 'u1', username: 'rotated', role: 'OPERATOR' }, session: { authenticated: true } }))

    const result = await httpApi.changeCredentials({
      currentPassword: 'orbit',
      newUsername: 'rotated',
      newPassword: 'new-secret',
    })
    const { url, init } = lastRequest()

    expect(result.user.username).toBe('rotated')
    expect(url).toBe(`${env.apiBaseUrl}/auth/change-credentials`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(String(init.body))).toEqual({
      currentPassword: 'orbit',
      newUsername: 'rotated',
      newPassword: 'new-secret',
    })
  })

  it('getServices GETs the project-scoped service list and maps the response', async () => {
    installFetch(
      mockResponse({
        services: [
          {
            id: 'svc-1',
            name: 'orders',
            namespace: 'orbit-demo',
            status: 'HEALTHY',
            source: 'KUBERNETES',
            observedAt: '2026-11-26T10:00:00Z',
            stale: false,
            cpuPercent: 21,
            memoryUsageMb: 220,
            memoryLimitMb: 512,
          },
        ],
      }),
    )

    const result = await httpApi.getServices('project 1')
    const { url, init } = lastRequest()

    expect(url).toBe(`${env.apiBaseUrl}/projects/project%201/services`)
    expect(init.method).toBe('GET')
    expect(init.body).toBeUndefined()
    expect(result.services[0].cpuPercent).toBe(21)
    expect(result.services[0].source).toBe('KUBERNETES')
    expect(result.services[0].observedAt).toBe('2026-11-26T10:00:00Z')
  })

  it('createService POSTs a workload registration payload', async () => {
    installFetch(mockResponse({ id: 'svc-new', name: 'checkout', namespace: 'orbit-demo', status: 'HEALTHY' }))

    const result = await httpApi.createService('project-1', {
      name: 'Checkout API',
      targetId: 'target-1',
      namespace: 'orbit-demo',
      workloadName: 'checkout-api',
      workloadKind: 'Deployment',
      selector: { app: 'checkout-api' },
    })
    const { url, init } = lastRequest()

    expect(result.name).toBe('checkout')
    expect(url).toBe(`${env.apiBaseUrl}/projects/project-1/services`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(String(init.body))).toEqual({
      name: 'Checkout API',
      targetId: 'target-1',
      namespace: 'orbit-demo',
      workloadName: 'checkout-api',
      workloadKind: 'Deployment',
      selector: { app: 'checkout-api' },
    })
  })

  it('cluster target methods use the project-scoped contract', async () => {
    installFetch(mockResponse({ targets: [] }))
    await httpApi.getClusterTargets('project 1')
    let request = lastRequest()
    expect(request.url).toBe(`${env.apiBaseUrl}/projects/project%201/cluster-targets`)
    expect(request.init.method).toBe('GET')

    installFetch(mockResponse({ id: 'target-1', name: 'local-kind' }))
    await httpApi.createClusterTarget('project-1', {
      name: 'local-kind',
      contextName: 'kind-orbit-cluster',
      credentialRef: 'local-kind',
      allowedNamespaces: ['orbit-demo'],
    })
    request = lastRequest()
    expect(request.url).toBe(`${env.apiBaseUrl}/projects/project-1/cluster-targets`)
    expect(request.init.method).toBe('POST')

    installFetch(mockResponse({ id: 'target-1', name: 'local-kind', enabled: true }))
    await httpApi.updateClusterTarget('project-1', 'target-1', {
      name: 'local-kind',
      contextName: 'kind-orbit-cluster',
      credentialRef: 'local-kind',
      allowedNamespaces: ['orbit-demo'],
      enabled: true,
    })
    request = lastRequest()
    expect(request.url).toBe(`${env.apiBaseUrl}/projects/project-1/cluster-targets/target-1`)
    expect(request.init.method).toBe('PUT')
  })

  it('injectFault POSTs the selected fault type', async () => {
    installFetch(
      mockResponse({
        incidentId: 'inc-1',
        incidentNumber: 'INC-001',
        serviceId: 'svc-1',
        faultType: 'OOM_KILLED',
        serviceStatus: 'UNHEALTHY',
      }),
    )

    const result = await httpApi.injectFault('svc-1', { faultType: 'OOM_KILLED' })
    const { url, init } = lastRequest()

    expect(result.incidentNumber).toBe('INC-001')
    expect(url).toBe(`${env.apiBaseUrl}/services/svc-1/inject-fault`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(String(init.body))).toEqual({ faultType: 'OOM_KILLED' })
  })

  it('requestDiagnosis POSTs to the incident diagnosis endpoint', async () => {
    installFetch(
      mockResponse({
        diagnosisId: 'diag-1',
        incidentId: 'INC-001',
        status: 'COMPLETED',
        diagnosis: {
          category: 'OOM_KILLED',
          summary: 'Heap exhausted',
          confidence: 0.9,
          evidenceReferences: ['kubernetes.pod.status'],
          explanation: 'Memory limit reached.',
          agentTrace: [{ node: 'parse_context', durationMs: 12, summary: 'Context parsed' }],
          securityFlags: { promptInjectionDetected: false, sanitizedInputs: [] },
        },
      }),
    )

    const result = await httpApi.requestDiagnosis('INC-001')
    const { url, init } = lastRequest()

    expect(url).toBe(`${env.apiBaseUrl}/incidents/INC-001/diagnosis`)
    expect(init.method).toBe('POST')
    expect(result.diagnosis.agentTrace?.[0].node).toBe('parse_context')
  })

  it('approveAction POSTs the human decision with credentials included', async () => {
    installFetch(mockResponse({ id: 'app-1', status: 'APPROVED' }))

    const result = await httpApi.approve('app-1', { comment: 'looks good' })
    const { url, init } = lastRequest()

    expect(result.status).toBe('APPROVED')
    expect(url).toBe(`${env.apiBaseUrl}/approvals/app-1/approve`)
    expect(init.method).toBe('POST')
    expect(init.credentials).toBe('include')
    expect(JSON.parse(String(init.body))).toEqual({ comment: 'looks good' })
  })

  it('verifyAction POSTs the 3-valued verification mode', async () => {
    installFetch(
      mockResponse({
        verificationId: 'verify-1',
        status: 'INCONCLUSIVE',
        checks: {
          kubernetesHealth: 'UNKNOWN',
          deploymentState: 'UNKNOWN',
          applicationHealth: 'UNKNOWN',
          relevantMetrics: 'STALE',
        },
      }),
    )

    const result = await httpApi.verifyAction('action-1', { verifyMode: 'SIMULATE_INCONCLUSIVE' })
    const { url, init } = lastRequest()

    expect(result.status).toBe('INCONCLUSIVE')
    expect(url).toBe(`${env.apiBaseUrl}/actions/action-1/verify`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(String(init.body))).toEqual({ verifyMode: 'SIMULATE_INCONCLUSIVE' })
  })

  it('maps documented error bodies to ApiCallError without swallowing details', async () => {
    installFetch(
      mockResponse(
        { error: { code: 'CREDENTIALS_ROTATION_REQUIRED', message: 'Rotate first.', details: { endpoint: '/projects' } } },
        { ok: false, status: 403, statusText: 'Forbidden' },
      ),
    )

    await expect(httpApi.getProjects()).rejects.toMatchObject({
      name: 'ApiCallError',
      code: 'CREDENTIALS_ROTATION_REQUIRED',
      message: 'Rotate first.',
      details: { endpoint: '/projects' },
    })
  })

  it('falls back to the HTTP status when an error body is not JSON', async () => {
    const broken = {
      ok: false,
      status: 503,
      statusText: 'Service Unavailable',
      json: async () => {
        throw new Error('not json')
      },
    } as unknown as Response
    installFetch(broken)

    const error = await httpApi.verifyAction('action-1').catch((reason: unknown) => reason)
    expect(error).toBeInstanceOf(ApiCallError)
    expect((error as ApiCallError).code).toBe('HTTP_503')
    expect((error as ApiCallError).message).toBe('Service Unavailable')
  })
})
