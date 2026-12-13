import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { ProtectedRoute } from '../components/ProtectedRoute'
import type { Role, UserSummary } from '../lib/types'

const mockState: { user: UserSummary | null; status: 'loading' | 'ready' } = {
  user: null,
  status: 'ready',
}

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: mockState.user,
    status: mockState.status,
    login: vi.fn(),
    register: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
    hasRole: (...roles: Role[]) => (mockState.user ? roles.includes(mockState.user.role) : false),
  }),
}))

function user(role: Role): UserSummary {
  return {
    id: 1,
    email: `${role.toLowerCase()}@opspilot.dev`,
    fullName: `${role} User`,
    role,
    active: true,
  }
}

function renderRoute(roles?: Role[]) {
  return render(
    <MemoryRouter initialEntries={['/audit']}>
      <Routes>
        <Route path="/login" element={<p>login page</p>} />
        <Route
          path="/audit"
          element={
            <ProtectedRoute roles={roles}>
              <p>audit content</p>
            </ProtectedRoute>
          }
        />
      </Routes>
    </MemoryRouter>,
  )
}

describe('ProtectedRoute', () => {
  it('redirects anonymous visitors to login', () => {
    mockState.user = null
    mockState.status = 'ready'
    renderRoute()
    expect(screen.getByText('login page')).toBeInTheDocument()
  })

  it('renders content for an allowed role', () => {
    mockState.user = user('ADMIN')
    renderRoute(['ADMIN'])
    expect(screen.getByText('audit content')).toBeInTheDocument()
  })

  it('shows an honest access denied state for the wrong role', () => {
    mockState.user = user('VIEWER')
    renderRoute(['ADMIN'])
    expect(screen.getByText(/access restricted/i)).toBeInTheDocument()
    expect(screen.queryByText('audit content')).not.toBeInTheDocument()
  })
})
