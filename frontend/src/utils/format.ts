function parse(iso: string): Date | null {
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? null : date
}

/** e.g. "7 Oct 2026, 09:15" — incident/service timestamps. */
export function formatDateTime(iso: string): string {
  const date = parse(iso)
  if (!date) return iso
  return new Intl.DateTimeFormat('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date)
}

/** e.g. "09:15" — audit timeline clock (UI §19). */
export function formatTime(iso: string): string {
  const date = parse(iso)
  if (!date) return iso
  return new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' }).format(date)
}

/** e.g. "7 Oct" — audit timeline day marker. */
export function formatDay(iso: string): string {
  const date = parse(iso)
  if (!date) return ''
  return new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' }).format(date)
}

/** Diagnosis confidence 0.91 → "91%" (UI §12). */
export function formatPercent(value: number): string {
  return `${Math.round(value * 100)}%`
}
