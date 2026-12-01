// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { ToastProvider } from './ToastProvider'
import { useToast } from './useToast'

function ToastHarness() {
  const toast = useToast()
  return (
    <div>
      <button type="button" onClick={() => toast.error({ id: 'err-1', title: 'API Offline', message: 'Check backend' })}>
        Trigger Error
      </button>
      <button type="button" onClick={() => toast.success('Recovered')}>
        Trigger Success
      </button>
    </div>
  )
}

describe('ToastProvider', () => {
  afterEach(() => {
    cleanup()
  })

  it('renders and dismisses toast notifications without duplicating identical IDs', async () => {
    render(
      <ToastProvider>
        <ToastHarness />
      </ToastProvider>,
    )

    fireEvent.click(screen.getByText('Trigger Error'))
    fireEvent.click(screen.getByText('Trigger Error'))

    expect(screen.getAllByText('API Offline')).toHaveLength(1)
    expect(screen.getByText('Check backend')).toBeTruthy()

    fireEvent.click(screen.getByLabelText('Dismiss notification: API Offline'))
    await waitFor(() => {
      expect(screen.queryByText('API Offline')).toBeNull()
    })
  })

  it('useToast is safe to call outside ToastProvider', () => {
    render(<ToastHarness />)
    expect(() => fireEvent.click(screen.getByText('Trigger Success'))).not.toThrow()
  })
})
