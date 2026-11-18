import { describe, expect, it } from 'vitest'
import { formatDateTime, formatDay, formatPercent, formatTime } from './format'

// Timezone is pinned to UTC via `env: { TZ: 'UTC' }` in vitest.config.ts,
// so these assertions are deterministic regardless of the host machine.

describe('formatDateTime', () => {
  it('formats a valid ISO timestamp as "7 Oct 2026, 09:15"', () => {
    expect(formatDateTime('2026-10-07T09:15:00Z')).toBe('7 Oct 2026, 09:15')
  })

  it('converts non-UTC offsets before formatting', () => {
    expect(formatDateTime('2026-10-07T09:15:00+05:30')).toBe('7 Oct 2026, 03:45')
  })

  it('returns the raw input for unparseable values', () => {
    expect(formatDateTime('not-a-date')).toBe('not-a-date')
    expect(formatDateTime('')).toBe('')
  })
})

describe('formatTime', () => {
  it('formats the clock portion only', () => {
    expect(formatTime('2026-10-07T09:15:00Z')).toBe('09:15')
  })

  it('returns the raw input for unparseable values', () => {
    expect(formatTime('not-a-date')).toBe('not-a-date')
  })
})

describe('formatDay', () => {
  it('formats the day marker "7 Oct"', () => {
    expect(formatDay('2026-10-07T09:15:00Z')).toBe('7 Oct')
  })

  it('returns an empty string for unparseable values', () => {
    expect(formatDay('not-a-date')).toBe('')
  })
})

describe('formatPercent', () => {
  it('converts 0.91 to "91%"', () => {
    expect(formatPercent(0.91)).toBe('91%')
  })

  it('rounds to the nearest whole percent', () => {
    expect(formatPercent(0.995)).toBe('100%')
    expect(formatPercent(0.004)).toBe('0%')
  })

  it('handles 0 and 1', () => {
    expect(formatPercent(0)).toBe('0%')
    expect(formatPercent(1)).toBe('100%')
  })
})
