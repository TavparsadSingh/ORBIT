// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { PolicyApprovalSection } from './PolicyApprovalSection'
import type { Incident } from '../../services/api/types'

/**
 * Regression coverage for approval-comment preservation: the comment must
 * survive a failed API call and only clear after confirmed success
 * (docs/UI_UX_REQUIREMENTS.md §15 — explicit human decision with audit trail).
 */

function makeIncident(): Incident {
  return {
    id: 'INC-TEST',
    serviceId: 'svc-test',
    serviceName: 'test',
    namespace: 'orbit-demo',
    failureType: 'Under Investigation',
    source: 'OPERATOR',
    status: 'PENDING_APPROVAL',
    createdAt: '2026-10-07T09:00:00Z',
    description: 'd',
    evidence: null,
    diagnosis: null,
    action: {
      id: 'action-1',
      incidentId: 'INC-TEST',
      type: 'RESTART',
      targetServiceId: 'svc-test',
      riskLevel: 'MEDIUM',
      approvalRequired: true,
      reason: 'r',
      state: 'PENDING_APPROVAL',
      policy: { result: 'PASSED', approvalRequired: true, reason: 'p' },
      expectedVerification: 'ev',
      createdAt: '2026-10-07T09:00:00Z',
      updatedAt: '2026-10-07T09:00:00Z',
    },
    approval: {
      id: 'approval-1',
      actionId: 'action-1',
      incidentId: 'INC-TEST',
      status: 'PENDING',
      requestedAt: '2026-10-07T09:00:00Z',
    },
    verification: null,
  }
}

afterEach(() => {
  cleanup()
})

function typeComment(value: string) {
  fireEvent.change(screen.getByLabelText('Comment (optional)'), { target: { value } })
}

function commentBox(): HTMLTextAreaElement {
  return screen.getByLabelText('Comment (optional)') as HTMLTextAreaElement
}

describe('PolicyApprovalSection — approval comment preservation', () => {
  it('keeps the comment visible when approval fails', async () => {
    const onApprove = vi.fn().mockResolvedValue(false)
    const onReject = vi.fn().mockResolvedValue(false)
    render(<PolicyApprovalSection incident={makeIncident()} busyKey={null} onApprove={onApprove} onReject={onReject} />)

    typeComment('Approve after checking logs')
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }))

    await waitFor(() => expect(onApprove).toHaveBeenCalledWith('Approve after checking logs'))
    expect(commentBox().value).toBe('Approve after checking logs')
  })

  it('keeps the comment visible when rejection fails', async () => {
    const onApprove = vi.fn().mockResolvedValue(false)
    const onReject = vi.fn().mockResolvedValue(false)
    render(<PolicyApprovalSection incident={makeIncident()} busyKey={null} onApprove={onApprove} onReject={onReject} />)

    typeComment('Reject — change window closed')
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }))

    await waitFor(() => expect(onReject).toHaveBeenCalledWith('Reject — change window closed'))
    expect(commentBox().value).toBe('Reject — change window closed')
  })

  it('clears the comment after confirmed approval success', async () => {
    const onApprove = vi.fn().mockResolvedValue(true)
    const onReject = vi.fn().mockResolvedValue(false)
    render(<PolicyApprovalSection incident={makeIncident()} busyKey={null} onApprove={onApprove} onReject={onReject} />)

    typeComment('Looks good')
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }))

    await waitFor(() => expect(commentBox().value).toBe(''))
  })

  it('clears the comment after confirmed rejection success', async () => {
    const onApprove = vi.fn().mockResolvedValue(false)
    const onReject = vi.fn().mockResolvedValue(true)
    render(<PolicyApprovalSection incident={makeIncident()} busyKey={null} onApprove={onApprove} onReject={onReject} />)

    typeComment('Not now')
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }))

    await waitFor(() => expect(commentBox().value).toBe(''))
  })

  it('preserves the comment exactly, including whitespace, and passes it to the correct callback', async () => {
    const exact = '  Approved after reviewing the evidence\nand the risk classification.  '
    const onApprove = vi.fn().mockResolvedValue(false)
    const onReject = vi.fn().mockResolvedValue(false)
    render(<PolicyApprovalSection incident={makeIncident()} busyKey={null} onApprove={onApprove} onReject={onReject} />)

    typeComment(exact)
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }))

    await waitFor(() => expect(onApprove).toHaveBeenCalledTimes(1))
    expect(onApprove).toHaveBeenCalledWith(exact)
    expect(onReject).not.toHaveBeenCalled()
    expect(commentBox().value).toBe(exact)
  })

  it('disables the Approve button and shows policy blocked warning when policy is BLOCKED', () => {
    const onApprove = vi.fn().mockResolvedValue(true)
    const onReject = vi.fn().mockResolvedValue(false)
    const incident = makeIncident()
    incident.action!.policy = {
      result: 'BLOCKED',
      approvalRequired: true,
      reason: 'Requested replica count (25) exceeds maximum allowable threshold (5).',
    }

    render(<PolicyApprovalSection incident={incident} busyKey={null} onApprove={onApprove} onReject={onReject} />)

    const approveBtn = screen.getByRole('button', { name: 'Approve' }) as HTMLButtonElement
    expect(approveBtn.disabled).toBe(true)
    expect(screen.getByText(/Execution Blocked by Policy/i)).toBeDefined()

    // Clicking disabled button does not trigger approve callback
    fireEvent.click(approveBtn)
    expect(onApprove).not.toHaveBeenCalled()
  })
})
