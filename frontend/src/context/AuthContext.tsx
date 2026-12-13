import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import { authApi } from '../lib/api'
import { tokenStore, UNAUTHORIZED_EVENT } from '../lib/session'
import type { Role, UserSummary } from '../lib/types'

type AuthStatus = 'loading' | 'ready'

interface AuthContextValue {
  user: UserSummary | null
  status: AuthStatus
  login: (email: string, password: string) => Promise<UserSummary>
  register: (payload: {
    fullName: string
    email: string
    password: string
    invitationToken: string
  }) => Promise<UserSummary>
  bootstrap: (payload: {
    fullName: string
    email: string
    password: string
    organizationName: string
    bootstrapToken: string
  }) => Promise<UserSummary>
  logout: () => Promise<void>
  refreshUser: () => Promise<void>
  hasRole: (...roles: Role[]) => boolean
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserSummary | null>(null)
  const [status, setStatus] = useState<AuthStatus>('loading')

  useEffect(() => {
    let active = true
    const token = tokenStore.get()
    if (!token) {
      setStatus('ready')
      return
    }
    authApi
      .me()
      .then((principal) => {
        if (active) setUser(principal)
      })
      .catch(() => {
        tokenStore.clear()
        if (active) setUser(null)
      })
      .finally(() => {
        if (active) setStatus('ready')
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    const handleUnauthorized = () => setUser(null)
    window.addEventListener(UNAUTHORIZED_EVENT, handleUnauthorized)
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, handleUnauthorized)
  }, [])

  const login = useCallback(async (email: string, password: string) => {
    const response = await authApi.login({ email, password })
    tokenStore.set(response.accessToken)
    setUser(response.user)
    setStatus('ready')
    return response.user
  }, [])

  const register = useCallback(
    async (payload: {
      fullName: string
      email: string
      password: string
      invitationToken: string
    }) => {
      const response = await authApi.register(payload)
      tokenStore.set(response.accessToken)
      setUser(response.user)
      setStatus('ready')
      return response.user
    },
    [],
  )

  const bootstrap = useCallback(
    async (payload: {
      fullName: string
      email: string
      password: string
      organizationName: string
      bootstrapToken: string
    }) => {
      const response = await authApi.bootstrap(payload)
      tokenStore.set(response.accessToken)
      setUser(response.user)
      setStatus('ready')
      return response.user
    },
    [],
  )

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } catch {
      // Stateless logout: clearing the local token is what actually ends the session.
    }
    tokenStore.clear()
    setUser(null)
  }, [])

  const refreshUser = useCallback(async () => {
    const principal = await authApi.me()
    setUser(principal)
  }, [])

  const hasRole = useCallback(
    (...roles: Role[]) => (user ? roles.includes(user.role) : false),
    [user],
  )

  const value = useMemo(
    () => ({ user, status, login, register, bootstrap, logout, refreshUser, hasRole }),
    [user, status, login, register, bootstrap, logout, refreshUser, hasRole],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider')
  }
  return context
}
