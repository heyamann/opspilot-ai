import { Navigate, Route, Routes } from 'react-router-dom'
import { AppShell } from './components/layout'
import { ProtectedRoute } from './components/ProtectedRoute'
import { PageLoader } from './components/ui'
import { useAuth } from './context/AuthContext'
import type { ReactNode } from 'react'
import LoginPage from './pages/LoginPage'
import RegisterPage from './pages/RegisterPage'
import DashboardPage from './pages/DashboardPage'
import ServicesPage from './pages/ServicesPage'
import ServiceDetailPage from './pages/ServiceDetailPage'
import ServiceIntegrationPage from './pages/ServiceIntegrationPage'
import IncidentsPage from './pages/IncidentsPage'
import IncidentDetailPage from './pages/IncidentDetailPage'
import LogsPage from './pages/LogsPage'
import InvestigationsPage from './pages/InvestigationsPage'
import ApprovalsPage from './pages/ApprovalsPage'
import ExecutionsPage from './pages/ExecutionsPage'
import AuditPage from './pages/AuditPage'
import SettingsPage from './pages/SettingsPage'
import NotFoundPage from './pages/NotFoundPage'

function PublicOnly({ children }: { children: ReactNode }) {
  const { user, status } = useAuth()
  if (status === 'loading') return <PageLoader />
  if (user) return <Navigate to="/" replace />
  return <>{children}</>
}

export default function App() {
  return (
    <Routes>
      <Route
        path="/login"
        element={
          <PublicOnly>
            <LoginPage />
          </PublicOnly>
        }
      />
      <Route
        path="/register"
        element={
          <PublicOnly>
            <RegisterPage />
          </PublicOnly>
        }
      />

      <Route
        element={
          <ProtectedRoute>
            <AppShell />
          </ProtectedRoute>
        }
      >
        <Route index element={<DashboardPage />} />
        <Route path="services" element={<ServicesPage />} />
        <Route path="services/:id" element={<ServiceDetailPage />} />
        <Route path="services/:id/integration" element={<ServiceIntegrationPage />} />
        <Route path="incidents" element={<IncidentsPage />} />
        <Route path="incidents/:id" element={<IncidentDetailPage />} />
        <Route path="logs" element={<LogsPage />} />
        <Route path="investigations" element={<InvestigationsPage />} />
        <Route path="approvals" element={<ApprovalsPage />} />
        <Route
          path="executions"
          element={
            <ProtectedRoute roles={['ADMIN', 'ENGINEER']}>
              <ExecutionsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="audit"
          element={
            <ProtectedRoute roles={['ADMIN']}>
              <AuditPage />
            </ProtectedRoute>
          }
        />
        <Route path="settings" element={<SettingsPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}
