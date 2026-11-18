import { Link } from 'react-router-dom'
import { Card } from '../components/Card'

export default function NotFoundPage() {
  return (
    <div className="page stack">
      <Card title="404 — screen not found">
        <p className="muted">The requested screen does not exist in the Phase 1 interface.</p>
        <p>
          <Link className="btn btn-primary" to="/dashboard">
            Back to dashboard
          </Link>
        </p>
      </Card>
    </div>
  )
}
