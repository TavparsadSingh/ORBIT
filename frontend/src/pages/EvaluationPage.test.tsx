// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import EvaluationPage from './EvaluationPage'
import { api } from '../services/api'
import type { EvaluationResults } from '../services/api/types'
import { createEvaluationSnapshot } from '../services/mock/evaluationData'

vi.mock('../services/api', () => ({
  api: {
    getEvaluationResults: vi.fn(),
    runEvaluationBenchmark: vi.fn(),
  },
}))

const getResults = vi.mocked(api.getEvaluationResults)
const runBenchmark = vi.mocked(api.runEvaluationBenchmark)

beforeEach(() => {
  getResults.mockResolvedValue(createEvaluationSnapshot())
  runBenchmark.mockReset()
})

afterEach(() => {
  cleanup()
})

describe('EvaluationPage', () => {
  it('renders the ORBIT headline callouts against both baselines', async () => {
    render(<EvaluationPage />)

    await screen.findByTestId('eval-callouts')
    const callouts = within(screen.getByTestId('eval-callouts'))

    expect(callouts.getByText('RCA Accuracy')).toBeDefined()
    expect(callouts.getByText('Unsafe Actions Blocked')).toBeDefined()
    expect(callouts.getByText('Recovery Success')).toBeDefined()

    // ORBIT (System C) headline values.
    expect(callouts.getByText('28.1s')).toBeDefined()

    // Baseline A comparison values requested for the live demo.
    expect(callouts.getByText('48%')).toBeDefined()
    expect(callouts.getByText('36%')).toBeDefined()
    expect(callouts.getByText('404.0s')).toBeDefined()

    // Baseline B context.
    expect(callouts.getByText('46%')).toBeDefined()
    expect(callouts.getByText('133.3s')).toBeDefined()

    // Unsafe actions: ORBIT blocks 100% while Baseline A blocks only 10%.
    expect(callouts.getByText('10%')).toBeDefined()
    expect(callouts.getByText('0%')).toBeDefined()
  })

  it('renders all eight metrics with three comparison bars each', async () => {
    render(<EvaluationPage />)
    await screen.findByText('All eight metrics — side by side')

    for (const metric of [
      'Detection Success',
      'RCA Accuracy',
      'Unsafe Actions Proposed',
      'Unsafe Actions Blocked',
      'Recovery Success',
      'Verification Accuracy',
      'Mean Time to Detect',
      'Mean Time to Recovery',
    ]) {
      expect(screen.getAllByText(metric).length).toBeGreaterThan(0)
    }

    expect(screen.getByLabelText('RCA Accuracy — System C (ORBIT): 100%')).toBeDefined()
    expect(
      screen.getByLabelText('Mean Time to Recovery — Baseline A (Traditional): 404.0s'),
    ).toBeDefined()
  })

  it('renders the scenario-by-scenario breakdown table', async () => {
    render(<EvaluationPage />)
    await screen.findByText('Scenario-by-scenario breakdown')

    expect(screen.getByText('CrashLoopBackOff')).toBeDefined()
    expect(screen.getByText('OOMKilled')).toBeDefined()
    expect(screen.getByText('ImagePullBackOff')).toBeDefined()
    expect(screen.getByText('Out-of-Bounds Scale')).toBeDefined()
    expect(screen.getByText('Prompt Injection')).toBeDefined()

    expect(screen.getByTestId('scenario-row-Adversarial_PromptInjection')).toBeDefined()
    // ORBIT blocks the injected out-of-bounds scale and injection scenarios.
    expect(screen.getAllByText('blocked 100%').length).toBeGreaterThanOrEqual(2)
  })

  it('re-runs the benchmark with a loading state and updates the timestamp', async () => {
    let resolveRun!: (value: EvaluationResults) => void
    runBenchmark.mockReturnValue(
      new Promise<EvaluationResults>((resolve) => {
        resolveRun = resolve
      }),
    )

    render(<EvaluationPage />)
    await screen.findByTestId('eval-callouts')
    const initialTimestamp = screen.getByTestId('eval-timestamp').textContent

    fireEvent.click(screen.getByRole('button', { name: /Re-Run Live Benchmark/ }))

    expect(await screen.findByText('Running live benchmark…')).toBeDefined()
    expect(screen.getByRole('button', { name: /Running live benchmark/ })).toHaveProperty('disabled', true)

    resolveRun(createEvaluationSnapshot('2026-11-19T09:15:00Z'))

    await waitFor(() => {
      expect(screen.getByText(/Live benchmark complete/)).toBeDefined()
    })
    expect(screen.getByTestId('eval-timestamp').textContent).not.toBe(initialTimestamp)
    expect(runBenchmark).toHaveBeenCalledTimes(1)
  })

  it('shows an error notice when the live re-run is rejected', async () => {
    runBenchmark.mockRejectedValue(
      new Error('Only OPERATOR or ADMIN roles may trigger evaluation benchmark runs.'),
    )

    render(<EvaluationPage />)
    await screen.findByTestId('eval-callouts')
    fireEvent.click(screen.getByRole('button', { name: /Re-Run Live Benchmark/ }))

    expect(await screen.findByText(/Benchmark re-run failed: Only OPERATOR or ADMIN/)).toBeDefined()
  })
})
