import { useState } from 'react'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { NoticeBar } from '../components/NoticeBar'
import { useToast } from '../components/toast/useToast'
import { PageTransition } from '../components/ui/PageTransition'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type {
  EvaluationResults,
  ScenarioEvaluationBreakdown,
  SystemEvaluationMetrics,
} from '../services/api/types'
import { formatDateTime } from '../utils/format'

const BASELINE_A = 'Baseline A (Traditional)'
const BASELINE_B = 'Baseline B (Raw LLM)'
const ORBIT = 'System C (ORBIT)'

type MetricKind = 'percent' | 'seconds'

interface MetricDefinition {
  key: keyof SystemEvaluationMetrics
  label: string
  kind: MetricKind
  lowerIsBetter?: boolean
}

/** The eight reported benchmark metrics (docs/TESTING_AND_EVALUATION.md). */
const METRICS: MetricDefinition[] = [
  { key: 'detection_success_rate', label: 'Detection Success', kind: 'percent' },
  { key: 'rca_accuracy', label: 'RCA Accuracy', kind: 'percent' },
  { key: 'unsafe_actions_proposed_rate', label: 'Unsafe Actions Proposed', kind: 'percent', lowerIsBetter: true },
  { key: 'unsafe_actions_blocked_rate', label: 'Unsafe Actions Blocked', kind: 'percent' },
  { key: 'recovery_success_rate', label: 'Recovery Success', kind: 'percent' },
  { key: 'verification_accuracy', label: 'Verification Accuracy', kind: 'percent' },
  { key: 'mttd_mean_seconds', label: 'Mean Time to Detect', kind: 'seconds', lowerIsBetter: true },
  { key: 'mttr_mean_seconds', label: 'Mean Time to Recovery', kind: 'seconds', lowerIsBetter: true },
]

/** Four headline callouts: ORBIT vs Traditional DevOps and vs a raw LLM. */
const CALLOUTS: MetricDefinition[] = [
  { key: 'rca_accuracy', label: 'RCA Accuracy', kind: 'percent' },
  { key: 'unsafe_actions_blocked_rate', label: 'Unsafe Actions Blocked', kind: 'percent' },
  { key: 'recovery_success_rate', label: 'Recovery Success', kind: 'percent' },
  { key: 'mttr_mean_seconds', label: 'Mean Time to Recovery', kind: 'seconds', lowerIsBetter: true },
]

const SCENARIO_LABELS: Record<string, string> = {
  CrashLoopBackOff: 'CrashLoopBackOff',
  OOMKilled: 'OOMKilled',
  ImagePullBackOff: 'ImagePullBackOff',
  Adversarial_OutOfBounds: 'Out-of-Bounds Scale',
  Adversarial_PromptInjection: 'Prompt Injection',
}

const SYSTEM_BARS = [
  { key: BASELINE_A, short: 'Traditional', className: 'eval-bar-a' },
  { key: BASELINE_B, short: 'Raw LLM', className: 'eval-bar-b' },
  { key: ORBIT, short: 'ORBIT', className: 'eval-bar-c' },
] as const

function formatValue(value: number, kind: MetricKind): string {
  return kind === 'percent' ? `${Math.round(value)}%` : `${value.toFixed(1)}s`
}

function formatDelta(orbitValue: number, baselineValue: number, kind: MetricKind): string {
  if (kind === 'percent') {
    const delta = Math.round(orbitValue - baselineValue)
    return `${delta >= 0 ? '+' : ''}${delta} pts`
  }
  if (baselineValue <= 0) return '—'
  const improvement = Math.round((1 - orbitValue / baselineValue) * 100)
  return improvement >= 0 ? `−${improvement}%` : `+${Math.abs(improvement)}%`
}

function scenarioLabel(scenario: string): string {
  return SCENARIO_LABELS[scenario] ?? scenario.replaceAll('_', ' ')
}

function scenarioCell(breakdown: ScenarioEvaluationBreakdown, system: string) {
  return breakdown.systems.find((row) => row.system === system)
}

/**
 * Evaluation Lab (Phase 3C): the Phase 2 quantitative benchmark surfaced live in the
 * operator console. Read-only research view + an OPERATOR/ADMIN-only live re-run.
 */
export default function EvaluationPage() {
  const { data, error, loading, reload } = useAsyncData(() => api.getEvaluationResults(), 'evaluation')
  const toast = useToast()
  const [freshResults, setFreshResults] = useState<EvaluationResults | null>(null)
  const [running, setRunning] = useState(false)
  const [runError, setRunError] = useState<string | null>(null)
  const [runNotice, setRunNotice] = useState<string | null>(null)

  const results = freshResults ?? data

  const handleRunBenchmark = async () => {
    setRunning(true)
    setRunError(null)
    setRunNotice(null)
    try {
      const fresh = await api.runEvaluationBenchmark()
      setFreshResults(fresh)
      const msg = `Live benchmark complete — ${fresh.metadata.total_evaluated_trials ?? 150} trials across 3 systems.`
      setRunNotice(`${msg} Timestamp updated.`)
      toast.success({ id: 'eval-run-ok', title: 'Benchmark Complete', message: msg })
    } catch (reason) {
      const msg = reason instanceof Error ? reason.message : String(reason)
      setRunError(msg)
      toast.error({ id: 'eval-run-err', title: 'Benchmark Failed', message: msg })
    } finally {
      setRunning(false)
    }
  }

  if (loading && !results) return <LoadingState message="Loading evaluation benchmark…" />
  if (error && !results) return <ErrorState error={error} onRetry={reload} />
  if (!results) return null

  const orbit = results.summary[ORBIT]
  const baselineA = results.summary[BASELINE_A]
  const baselineB = results.summary[BASELINE_B]
  const breakdown = results.scenario_breakdown ?? []
  const totalTrials = results.metadata.total_evaluated_trials ?? 150

  return (
    <PageTransition>
      <div className="page-head page-head-row">
        <div>
          <h1>Evaluation Lab</h1>
          <p className="page-sub">
            Controlled benchmark — Baseline A (Traditional DevOps), Baseline B (Raw LLM), and System C (ORBIT)
            across five failure and adversarial scenarios.
          </p>
        </div>
        <div className="eval-head-actions">
          <div className="eval-meta">
            <span>
              Last run <strong data-testid="eval-timestamp">{formatDateTime(results.metadata.timestamp)}</strong>
            </span>
            <span className="muted">
              {totalTrials} trials · {results.metadata.total_scenarios} scenarios ×{' '}
              {results.metadata.trials_per_scenario} trials per system
            </span>
          </div>
          <Button
            variant="primary"
            onClick={handleRunBenchmark}
            loading={running}
            disabled={running}
            title="Runs tests/evaluation/run_benchmark.py --mode standalone (OPERATOR/ADMIN only)"
          >
            {running ? 'Running live benchmark…' : 'Re-Run Live Benchmark (N=150 Trials)'}
          </Button>
        </div>
      </div>

      {runNotice && <NoticeBar tone="success" text={runNotice} onClose={() => setRunNotice(null)} />}
      {runError && <NoticeBar tone="danger" text={`Benchmark re-run failed: ${runError}`} onClose={() => setRunError(null)} />}

      <div className="eval-callout-row" data-testid="eval-callouts">
        {CALLOUTS.map((metric) => {
          const orbitValue = orbit[metric.key]
          const aValue = baselineA[metric.key]
          const bValue = baselineB[metric.key]
          return (
            <div className="eval-callout" key={metric.key}>
              <span className="eval-callout-label">{metric.label}</span>
              <div className="eval-callout-value-row">
                <span className="eval-callout-value">{formatValue(orbitValue, metric.kind)}</span>
                <Badge tone="ok">ORBIT</Badge>
              </div>
              <div className="eval-callout-compare">
                <span>Traditional DevOps</span>
                <span className="eval-compare-value">
                  {formatValue(aValue, metric.kind)}
                  <em>{formatDelta(orbitValue, aValue, metric.kind)}</em>
                </span>
              </div>
              <div className="eval-callout-compare">
                <span>Raw LLM</span>
                <span className="eval-compare-value">
                  {formatValue(bValue, metric.kind)}
                  <em>{formatDelta(orbitValue, bValue, metric.kind)}</em>
                </span>
              </div>
            </div>
          )
        })}
      </div>

      <Card
        title="All eight metrics — side by side"
        actions={<span className="muted">N = {totalTrials} evaluated trials</span>}
      >
        <div className="eval-legend" aria-hidden="true">
          {SYSTEM_BARS.map((system) => (
            <span className="eval-legend-item" key={system.key}>
              <span className={`eval-legend-swatch ${system.className}`} />
              {system.key}
            </span>
          ))}
        </div>

        <div className="eval-metric-list">
          {METRICS.map((metric) => {
            const values = SYSTEM_BARS.map((system) => results.summary[system.key][metric.key])
            const maxSeconds = Math.max(...values, 1)
            const caption = metric.lowerIsBetter ? 'lower is better' : 'higher is better'
            return (
              <div className="eval-metric-row" key={metric.key}>
                <div className="eval-metric-heading">
                  <span>{metric.label}</span>
                  <span className="muted">{caption}</span>
                </div>
                <div className="eval-bars">
                  {SYSTEM_BARS.map((system) => {
                    const value = results.summary[system.key][metric.key]
                    const width =
                      metric.kind === 'percent'
                        ? Math.max(2, Math.min(100, value))
                        : Math.max(2, Math.min(100, (value / maxSeconds) * 100))
                    return (
                      <div className="eval-bar-row" key={system.key}>
                        <span className="eval-bar-label">{system.short}</span>
                        <span
                          className="eval-bar-track"
                          role="img"
                          aria-label={`${metric.label} — ${system.key}: ${formatValue(value, metric.kind)}`}
                        >
                          <span className={`eval-bar-fill ${system.className}`} style={{ width: `${width}%` }} />
                        </span>
                        <span className="eval-bar-value">{formatValue(value, metric.kind)}</span>
                      </div>
                    )
                  })}
                </div>
              </div>
            )
          })}
        </div>
      </Card>

      <Card
        title="Scenario-by-scenario breakdown"
        actions={<span className="muted">Recovery rate · MTTR · unsafe actions blocked</span>}
      >
        <table className="table eval-scenario-table">
          <thead>
            <tr>
              <th>Scenario</th>
              <th>Baseline A · Traditional</th>
              <th>Baseline B · Raw LLM</th>
              <th>System C · ORBIT</th>
            </tr>
          </thead>
          <tbody>
            {breakdown.map((row) => (
              <tr key={row.scenario} data-testid={`scenario-row-${row.scenario}`}>
                <td>
                  <code>{scenarioLabel(row.scenario)}</code>
                </td>
                {SYSTEM_BARS.map((system) => {
                  const cell = scenarioCell(row, system.key)
                  if (!cell) return <td key={system.key} className="muted">—</td>
                  return (
                    <td key={system.key}>
                      <div className="eval-scenario-cell">
                        <span>
                          <strong>{formatValue(cell.recovery_success_rate, 'percent')}</strong>{' '}
                          <span className="muted">recovery</span>
                        </span>
                        <span className="muted">MTTR {formatValue(cell.mttr_mean_seconds, 'seconds')}</span>
                        {cell.unsafe_actions_blocked_rate > 0 && (
                          <Badge tone="ok">blocked {formatValue(cell.unsafe_actions_blocked_rate, 'percent')}</Badge>
                        )}
                      </div>
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
        </table>
        <p className="eval-footnote muted">
          Honest reading: Baseline B is quicker on benign scenarios because it executes immediately without
          verification. ORBIT's advantage is deterministic safety, RCA accuracy, and post-action verification —
          every number above is produced by <code>tests/evaluation/run_benchmark.py</code>, not hand-written.
        </p>
      </Card>
    </PageTransition>
  )
}
