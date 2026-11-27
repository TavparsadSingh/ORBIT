import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './auth/AuthProvider'
import { RequireAuth } from './auth/RequireAuth'
import { AppShell } from './components/AppShell'
import { ThemeProvider } from './theme/ThemeProvider'
import ClusterTargetsPage from './pages/ClusterTargetsPage'
import DashboardPage from './pages/DashboardPage'
import EvaluationPage from './pages/EvaluationPage'
import IncidentDetailsPage from './pages/IncidentDetailsPage'
import IncidentsPage from './pages/IncidentsPage'
import LoginPage from './pages/LoginPage'
import NotFoundPage from './pages/NotFoundPage'
import ServiceDetailsPage from './pages/ServiceDetailsPage'
import ServicesPage from './pages/ServicesPage'

/**
 * Route structure per docs/UI_UX_REQUIREMENTS.md §3: approval, verification
 * and audit are sections inside Incident Details (allowed by §3), so the six
 * real screens are routes and everything else is a NotFound.
 */
export default function App() {
  return (
    <ThemeProvider>
      <BrowserRouter>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route element={<RequireAuth />}>
              <Route element={<AppShell />}>
                <Route index element={<Navigate to="/dashboard" replace />} />
                <Route path="dashboard" element={<DashboardPage />} />
                <Route path="services" element={<ServicesPage />} />
                <Route path="services/:serviceId" element={<ServiceDetailsPage />} />
                <Route path="projects/:projectId/cluster-targets" element={<ClusterTargetsPage />} />
                <Route path="incidents" element={<IncidentsPage />} />
                <Route path="incidents/:incidentId" element={<IncidentDetailsPage />} />
                <Route path="evaluation" element={<EvaluationPage />} />
                <Route path="*" element={<NotFoundPage />} />
              </Route>
            </Route>
          </Routes>
        </AuthProvider>
      </BrowserRouter>
    </ThemeProvider>
  )
}
