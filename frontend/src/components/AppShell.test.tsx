// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { AppShell } from './AppShell'
import * as mockApiModule from '../services/mock/mockApi'

vi.mock('../auth/useAuth', () => ({
  useAuth: () => ({
    user: { id: 'user-1', username: 'operator', role: 'OPERATOR' },
    logout: vi.fn(),
  }),
}))

vi.mock('../config/env', () => ({
  env: { useMock: true, apiBase: '/api/v1' },
}))

afterEach(() => {
  cleanup()
})

describe('AppShell', () => {
  it('renders brand, navigation, mock pill, and Reset Demo button', () => {
    render(
      <MemoryRouter>
        <AppShell />
      </MemoryRouter>,
    )

    expect(screen.getByText('ORBIT')).toBeDefined()
    expect(screen.getByText('mock api')).toBeDefined()
    expect(screen.getByRole('link', { name: 'Evaluation Lab' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'Reset Demo' })).toBeDefined()
  })

  it('triggers resetDemoState and displays confirmation notification when Reset Demo is clicked', () => {
    const spy = vi.spyOn(mockApiModule, 'resetDemoState')
    render(
      <MemoryRouter>
        <AppShell />
      </MemoryRouter>,
    )

    const resetBtn = screen.getByRole('button', { name: 'Reset Demo' })
    fireEvent.click(resetBtn)

    expect(spy).toHaveBeenCalled()
    expect(screen.getByText(/Demo state reset: clean seed state/i)).toBeDefined()
  })
})
