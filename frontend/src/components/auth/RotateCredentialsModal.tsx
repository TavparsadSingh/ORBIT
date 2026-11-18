import { useState } from 'react'
import type { FormEvent } from 'react'
import { useAuth } from '../../auth/useAuth'
import { Button } from '../Button'
import { NoticeBar } from '../NoticeBar'

export function RotateCredentialsModal() {
  const { user, mustChangeCredentials, changeCredentials } = useAuth()
  const [newUsername, setNewUsername] = useState(user?.username || 'operator-lead')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  if (!mustChangeCredentials) return null

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)

    if (!newUsername.trim()) {
      setError('Please provide a new username.')
      return
    }
    if (newPassword.length < 5) {
      setError('Password must be at least 5 characters.')
      return
    }
    if (newPassword !== confirmPassword) {
      setError('Passwords do not match.')
      return
    }

    setLoading(true)
    try {
      await changeCredentials(newUsername.trim(), newPassword)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update credentials')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal-dialog" style={{ maxWidth: 480 }}>
        <div className="modal-header">
          <h2 style={{ margin: 0, fontSize: '1.2rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <span>🔐</span> Rotate Default Credentials
          </h2>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
            <p className="field-hint" style={{ margin: 0 }}>
              Your operator account was provisioned with default bootstrap credentials.
              Please establish your personalized credentials before accessing the Kubernetes Control Plane.
            </p>

            {error && <NoticeBar tone="danger" text={error} onClose={() => setError(null)} />}

            <div className="field-group">
              <label className="field-label" htmlFor="rotate-username">New Username</label>
              <input
                id="rotate-username"
                className="text-input"
                type="text"
                value={newUsername}
                onChange={(e) => setNewUsername(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="rotate-password">New Password</label>
              <input
                id="rotate-password"
                className="text-input"
                type="password"
                placeholder="At least 5 characters"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="rotate-confirm">Confirm Password</label>
              <input
                id="rotate-confirm"
                className="text-input"
                type="password"
                placeholder="Re-enter new password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                required
              />
            </div>
          </div>

          <div className="modal-footer" style={{ marginTop: '1.5rem', display: 'flex', justifyContent: 'flex-end' }}>
            <Button type="submit" variant="primary" disabled={loading}>
              {loading ? 'Encrypting & Saving...' : 'Save & Unlock Dashboard'}
            </Button>
          </div>
        </form>
      </div>
    </div>
  )
}
