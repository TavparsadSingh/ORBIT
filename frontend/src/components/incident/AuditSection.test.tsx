// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { AuditSection } from './AuditSection'
import type { AuditEvent } from '../../services/api/types'

afterEach(() => {
  cleanup()
})

describe('AuditSection', () => {
  const sampleEvents: AuditEvent[] = [
    {
      id: 'audit-1',
      timestamp: '2026-10-07T09:15:00Z',
      label: 'Incident Created',
      detail: 'Source OPERATOR — payments',
    },
  ]

  it('renders LoadingState when loading and events is empty', () => {
    render(<AuditSection events={[]} loading={true} />)
    expect(screen.getByText('Loading audit history…')).toBeDefined()
  })

  it('renders EmptyState when not loading and events is empty', () => {
    render(<AuditSection events={[]} loading={false} />)
    expect(screen.getByText('No audit entries yet')).toBeDefined()
  })

  it('renders Timeline and does not flash LoadingState when loading with existing events', () => {
    render(<AuditSection events={sampleEvents} loading={true} />)
    expect(screen.queryByText('Loading audit history…')).toBeNull()
    expect(screen.getByText('Incident Created')).toBeDefined()
  })

  it('displays the event count in card actions', () => {
    render(<AuditSection events={sampleEvents} loading={false} />)
    expect(screen.getByText('1 events')).toBeDefined()
  })
})
