import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../../services/api'
import type { FaultType } from '../../services/api/types'
import { Button } from '../Button'
import { NoticeBar } from '../NoticeBar'
import { useToast } from '../toast/useToast'

interface Props {
  serviceId: string
  serviceName: string
  onFaultInjected?: () => void
}

export function FaultInjector({ serviceId, serviceName, onFaultInjected }: Props) {
  const navigate = useNavigate()
  const toast = useToast()
  const [selectedFault, setSelectedFault] = useState('CRASH_LOOP_BACKOFF')
  const [loading, setLoading] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)

  const handleInject = async () => {
    setLoading(true)
    setNotice(null)

    try {
      const data = await api.injectFault(serviceId, { faultType: selectedFault as FaultType })
      const msg = `Fault injected into ${serviceName}! Incident ${data.incidentNumber} created.`
      setNotice(msg)
      toast.warning({ id: `fault-${serviceId}`, title: 'Fault Injected', message: msg })
      if (onFaultInjected) onFaultInjected()

      // Give operator a button to jump directly to incident investigation
      setTimeout(() => {
        navigate(`/incidents/${data.incidentNumber || data.incidentId}`)
      }, 1200)
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : 'Fault injection failed'
      setNotice(errMsg)
      toast.error({ id: `fault-err-${serviceId}`, title: 'Fault Injection Failed', message: errMsg })
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="card" style={{ marginTop: '1.5rem', border: '1px dashed #dc2626', background: 'rgba(239, 68, 68, 0.04)' }}>
      <div className="card-header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h3 style={{ margin: 0, fontSize: '1rem', color: '#ef4444', display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
            <span>⚠️</span> Real-Time Fault Injection Simulator
          </h3>
          <p style={{ margin: '0.25rem 0 0', fontSize: '0.85rem', color: '#a1a1aa' }}>
            Inject an active Kubernetes failure into this workload to test LangGraph AI diagnosis and policy guardrails.
          </p>
        </div>
      </div>

      <div style={{ marginTop: '1rem', display: 'flex', gap: '0.75rem', alignItems: 'center', flexWrap: 'wrap' }}>
        <select
          className="text-input"
          style={{ width: 'auto', minWidth: 260 }}
          value={selectedFault}
          onChange={(e) => setSelectedFault(e.target.value)}
        >
          <option value="CRASH_LOOP_BACKOFF">CrashLoopBackOff (Fatal Panic Exit)</option>
          <option value="OOM_KILLED">OOMKilled (CGroup 512MB Exceeded)</option>
          <option value="PERSISTENT_OOM">PersistentOOM (Recovery Cannot Hold — verify FAILED)</option>
          <option value="IMAGE_PULL_BACKOFF">ImagePullBackOff (Invalid Image Tag)</option>
          <option value="HIGH_LATENCY">HighLatency (CPU Throttling & Queue Saturation)</option>
        </select>

        <Button
          type="button"
          variant="danger"
          disabled={loading}
          onClick={handleInject}
        >
          {loading ? 'Injecting Telemetry Fault...' : 'Trigger Live Failure'}
        </Button>
      </div>

      {notice && (
        <div style={{ marginTop: '0.75rem' }}>
          <NoticeBar tone="warn" text={notice} onClose={() => setNotice(null)} />
        </div>
      )}
    </div>
  )
}
