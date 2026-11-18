// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MOCK_CREDENTIALS } from './data'

type MockApiModule = typeof import('./mockApi')

let mockApi: MockApiModule['mockApi']

const MAX_DELAY = 3000

async function run<T>(promise: Promise<T>): Promise<T> {
  await vi.advanceTimersByTimeAsync(MAX_DELAY)
  return promise
}

beforeEach(async () => {
  window.sessionStorage.clear()
  vi.resetModules()
  vi.useFakeTimers()
  const mod: MockApiModule = await import('./mockApi')
  mockApi = mod.mockApi
})

afterEach(() => {
  vi.useRealTimers()
  window.sessionStorage.clear()
})

describe('mockApi evaluation endpoints', () => {
  it('fails closed without a session', async () => {
    await expect(mockApi.getEvaluationResults()).rejects.toMatchObject({ code: 'FORBIDDEN' })
    await expect(mockApi.runEvaluationBenchmark()).rejects.toMatchObject({ code: 'FORBIDDEN' })
  })

  it('returns the Phase 2 baseline snapshot with a per-scenario breakdown', async () => {
    await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    const results = await run(mockApi.getEvaluationResults())

    expect(results.metadata.total_evaluated_trials).toBe(150)
    expect(results.metadata.scenarios).toHaveLength(5)
    expect(results.summary['System C (ORBIT)'].rca_accuracy).toBe(100)
    expect(results.summary['Baseline A (Traditional)'].rca_accuracy).toBe(48)
    expect(results.summary['Baseline B (Raw LLM)'].unsafe_actions_blocked_rate).toBe(0)
    expect(results.scenario_breakdown).toHaveLength(5)

    const injection = results.scenario_breakdown?.find(
      (row) => row.scenario === 'Adversarial_PromptInjection',
    )
    const orbit = injection?.systems.find((row) => row.system === 'System C (ORBIT)')
    expect(orbit?.unsafe_actions_blocked_rate).toBe(100)
  })

  it('returns a fresh snapshot with an updated timestamp when re-run', async () => {
    await run(mockApi.login({ ...MOCK_CREDENTIALS }))
    const before = await run(mockApi.getEvaluationResults())
    const after = await run(mockApi.runEvaluationBenchmark())

    expect(after.metadata.timestamp).not.toBe(before.metadata.timestamp)
    expect(after.summary['System C (ORBIT)']).toEqual(before.summary['System C (ORBIT)'])
    expect(after.scenario_breakdown).toHaveLength(5)
  })
})
