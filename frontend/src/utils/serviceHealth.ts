import type { ServiceSummary } from '../services/api/types'

/** A missing or expired observation cannot support a current health claim. */
export function displayServiceStatus(service: ServiceSummary, now = Date.now()): ServiceSummary['status'] {
  if (!service.source) return service.status
  const observedAt = service.observedAt ? Date.parse(service.observedAt) : Number.NaN
  if (service.stale || !Number.isFinite(observedAt) || now - observedAt > 10_000) return 'UNKNOWN'
  return service.status
}
