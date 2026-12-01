import { Activity, Bot, Cpu, Radio } from 'lucide-react'
import { env } from '../config/env'
import type { ServiceSummary } from '../services/api/types'

interface Props {
  apiStatus: 'UP' | 'DOWN' | 'CHECKING'
  services: ServiceSummary[]
  telemetryPaused: boolean
  telemetryError: boolean
  lastSyncedAt: string | null
}

export function SystemHealthStrip({
  apiStatus,
  services,
  telemetryPaused,
  telemetryError,
  lastSyncedAt,
}: Props) {
  const unhealthyCount = services.filter((s) => s.status === 'UNHEALTHY').length
  const degradedCount = services.filter((s) => s.status === 'DEGRADED' || s.status === 'UNKNOWN').length
  const healthyCount = services.filter((s) => s.status === 'HEALTHY').length

  const clusterTone =
    services.length === 0
      ? 'neutral'
      : unhealthyCount > 0
        ? 'danger'
        : degradedCount > 0
          ? 'warn'
          : 'ok'

  const apiTone = apiStatus === 'UP' ? 'ok' : apiStatus === 'CHECKING' ? 'warn' : 'danger'
  const syncTone = telemetryError ? 'danger' : telemetryPaused ? 'warn' : 'ok'

  return (
    <section className="health-strip" aria-label="System and API health">
      <div className="health-node">
        <div className="health-dot-wrap" aria-hidden="true">
          {apiStatus === 'UP' && <span className="health-pulse" />}
          <span className={`health-dot health-dot-${apiTone}`} />
        </div>
        <div className="health-node-meta">
          <div className="health-node-title">
            <Cpu size={13} aria-hidden="true" />
            <span>Control Plane API</span>
          </div>
          <div className="health-node-sub">
            {env.useMock
              ? 'UP (In-Browser Mock)'
              : apiStatus === 'UP'
                ? 'UP · /api/v1/health'
                : apiStatus === 'CHECKING'
                  ? 'Probing /api/v1/health…'
                  : 'Unreachable'}
          </div>
        </div>
      </div>

      <div className="health-node">
        <div className="health-dot-wrap" aria-hidden="true">
          {clusterTone === 'ok' && <span className="health-pulse" />}
          <span className={`health-dot health-dot-${clusterTone}`} />
        </div>
        <div className="health-node-meta">
          <div className="health-node-title">
            <Activity size={13} aria-hidden="true" />
            <span>Cluster Workloads</span>
          </div>
          <div className="health-node-sub">
            {services.length === 0
              ? 'No services registered'
              : `${healthyCount}/${services.length} Healthy${unhealthyCount > 0 ? ` · ${unhealthyCount} Unhealthy` : ''}`}
          </div>
        </div>
      </div>

      <div className="health-node" title="Full dependency health requires /api/v1/health/dependencies on backend">
        <div className="health-dot-wrap" aria-hidden="true">
          <span className={`health-dot health-dot-${env.useMock ? 'ok' : 'info'}`} style={{ background: 'var(--info)' }} />
        </div>
        <div className="health-node-meta">
          <div className="health-node-title">
            <Bot size={13} aria-hidden="true" />
            <span>AI Reasoning</span>
          </div>
          <div className="health-node-sub">
            {env.useMock ? 'Simulated (Evidence-grounded)' : 'Standby · Invoked on diagnose'}
          </div>
        </div>
      </div>

      <div className="health-node">
        <div className="health-dot-wrap" aria-hidden="true">
          {syncTone === 'ok' && <span className="health-pulse" />}
          <span className={`health-dot health-dot-${syncTone}`} />
        </div>
        <div className="health-node-meta">
          <div className="health-node-title">
            <Radio size={13} aria-hidden="true" />
            <span>Telemetry Sync</span>
          </div>
          <div className="health-node-sub">
            {telemetryError
              ? 'Refresh failed (retrying)'
              : telemetryPaused
                ? 'Paused by operator'
                : lastSyncedAt
                  ? `Live · ${lastSyncedAt}`
                  : 'Live · 3s interval'}
          </div>
        </div>
      </div>
    </section>
  )
}
