// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AuthContext } from '../auth/context'
import { ThemeProvider } from '../theme/ThemeProvider'
import AboutPage from './AboutPage'

describe('AboutPage', () => {
  afterEach(() => {
    cleanup()
  })

  it('renders Varko-style study sections, benchmark metrics, and Sign In when logged out', () => {
    render(
      <ThemeProvider>
        <AuthContext.Provider
          value={{
            user: null,
            mustChangeCredentials: false,
            login: vi.fn(),
            completeCredentialRotation: vi.fn(),
            logout: vi.fn(),
          }}
        >
          <MemoryRouter>
            <AboutPage />
          </MemoryRouter>
        </AuthContext.Provider>
      </ThemeProvider>,
    )

    expect(screen.getByText(/Without Being Trusted to Touch It/i)).toBeTruthy()
    expect(screen.getAllByText(/100\.0%/).length).toBeGreaterThanOrEqual(2)
    expect(screen.getAllByText(/28\.08s/).length).toBeGreaterThanOrEqual(1)
    expect(screen.getByText('SEC-07 Least-Privilege RBAC')).toBeTruthy()
    expect(screen.getAllByText('Sign In').length).toBeGreaterThanOrEqual(1)
  })

  it('renders Return to Console when authenticated', () => {
    render(
      <ThemeProvider>
        <AuthContext.Provider
          value={{
            user: { id: 'u-1', username: 'operator', role: 'OPERATOR' },
            mustChangeCredentials: false,
            login: vi.fn(),
            completeCredentialRotation: vi.fn(),
            logout: vi.fn(),
          }}
        >
          <MemoryRouter>
            <AboutPage />
          </MemoryRouter>
        </AuthContext.Provider>
      </ThemeProvider>,
    )

    expect(screen.getAllByText('Return to Console').length).toBeGreaterThanOrEqual(1)
    expect(screen.getByText('Open Live Evaluation Lab')).toBeTruthy()
  })

  it('switches the interactive 5-layer control loop detail panel on click', async () => {
    render(
      <ThemeProvider>
        <AuthContext.Provider
          value={{
            user: null,
            mustChangeCredentials: false,
            login: vi.fn(),
            completeCredentialRotation: vi.fn(),
            logout: vi.fn(),
          }}
        >
          <MemoryRouter>
            <AboutPage />
          </MemoryRouter>
        </AuthContext.Provider>
      </ThemeProvider>,
    )

    expect(screen.getByText(/LAYER 01 · INTENT INVARIANT/i)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: /LAYER 04/i }))
    await waitFor(() => {
      expect(screen.getByText(/LAYER 04 · CONTROL INVARIANT/i)).toBeTruthy()
    })
    expect(screen.getByText(/Deterministic allow-list \(3 tools\)/i)).toBeTruthy()
  })
})
