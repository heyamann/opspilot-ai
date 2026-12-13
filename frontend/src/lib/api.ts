import axios, { AxiosError } from 'axios'
import { tokenStore, UNAUTHORIZED_EVENT } from './session'
import type {
  ApiErrorBody,
  ApprovalDetail,
  ApprovalSummary,
  AuthResponse,
  AuditEntry,
  DashboardMetrics,
  DashboardSummary,
  ExecutionSummary,
  HealthCheckResponse,
  IncidentDetail,
  IncidentSeverity,
  IncidentStatus,
  IncidentSummary,
  InvestigationDetail,
  InvestigationSummary,
  LogEntry,
  LogSeverity,
  PageResponse,
  ServiceDetail,
  IntegrationView,
  CredentialCreated,
  HealthHistory,
  IncidentEvidenceView,
  InvitationCreated,
  OrganizationInvitation,
  OrganizationView,
  RegistrationStatus,
  ServiceEnvironment,
  ServiceSummary,
  ToolDescriptor,
  ToolExecutionResponse,
  UserSummary,
  Role,
} from './types'

const baseURL = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? 'http://localhost:8080/api/v1'

export const api = axios.create({
  baseURL,
  timeout: 20000,
  headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
})

api.interceptors.request.use((config) => {
  const token = tokenStore.get()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

api.interceptors.response.use(
  (response) => response,
  (error: AxiosError) => {
    const status = error.response?.status
    const url = error.config?.url ?? ''
    if (status === 401 && !url.includes('/auth/login') && !url.includes('/auth/register')) {
      tokenStore.clear()
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT))
    }
    return Promise.reject(error)
  },
)

export function getErrorMessage(error: unknown): string {
  if (error instanceof AxiosError) {
    const body = error.response?.data as ApiErrorBody | undefined
    if (body?.message) {
      const details = body.details ? Object.values(body.details).filter(Boolean) : []
      return details.length > 0 ? `${body.message}: ${details.join('; ')}` : body.message
    }
    if (error.code === 'ERR_NETWORK') {
      return `Cannot reach the OpsPilot API at ${baseURL}. Confirm the backend is running.`
    }
    return error.message
  }
  if (error instanceof Error) {
    return error.message
  }
  return 'An unexpected error occurred.'
}

type Query = Record<string, string | number | boolean | undefined>

export const authApi = {
  login: (payload: { email: string; password: string }) =>
    api.post<AuthResponse>('/auth/login', payload).then((response) => response.data),
  register: (payload: { email: string; fullName: string; password: string; invitationToken: string }) =>
    api.post<AuthResponse>('/auth/register', payload).then((response) => response.data),
  bootstrap: (payload: {
    email: string
    fullName: string
    password: string
    organizationName: string
    bootstrapToken: string
  }) => api.post<AuthResponse>('/auth/bootstrap', payload).then((response) => response.data),
  registrationStatus: () =>
    api.get<RegistrationStatus>('/auth/registration').then((response) => response.data),
  me: () => api.get<UserSummary>('/auth/me').then((response) => response.data),
  logout: () => api.post('/auth/logout'),
  changePassword: (payload: { currentPassword: string; newPassword: string }) =>
    api.post('/auth/change-password', payload),
}

export const organizationsApi = {
  current: () => api.get<OrganizationView>('/organizations/current').then((response) => response.data),
  invitations: () =>
    api.get<OrganizationInvitation[]>('/organizations/invitations').then((response) => response.data),
  invite: (payload: { email: string; role: Role }) =>
    api.post<InvitationCreated>('/organizations/invitations', payload).then((response) => response.data),
  revokeInvitation: (id: number) =>
    api.delete<OrganizationInvitation>(`/organizations/invitations/${id}`).then((response) => response.data),
}

export const dashboardApi = {
  summary: () => api.get<DashboardSummary>('/dashboard/summary').then((response) => response.data),
  metrics: () => api.get<DashboardMetrics>('/dashboard/metrics').then((response) => response.data),
}

export const servicesApi = {
  list: (params: Query) =>
    api.get<PageResponse<ServiceSummary>>('/services', { params }).then((response) => response.data),
  get: (id: number) => api.get<ServiceDetail>(`/services/${id}`).then((response) => response.data),
  dependencies: (id: number) =>
    api.get<ServiceDetail['dependencies']>(`/services/${id}/dependencies`).then((response) => response.data),
  create: (payload: {
    name: string
    description: string
    environment: ServiceEnvironment
    owningTeam: string
    healthStatus?: string
    dependencyIds?: number[]
  }) => api.post<ServiceSummary>('/services', payload).then((response) => response.data),
  update: (
    id: number,
    payload: {
      name: string
      description: string
      environment: ServiceEnvironment
      owningTeam: string
      healthStatus?: string
      dependencyIds?: number[]
    },
  ) => api.put<ServiceSummary>(`/services/${id}`, payload).then((response) => response.data),
  archive: (id: number) =>
    api.post<ServiceSummary>(`/services/${id}/archive`).then((response) => response.data),
  healthCheck: (id: number) =>
    api.post<HealthCheckResponse>(`/services/${id}/health-check`).then((response) => response.data),
  integration: (id: number) =>
    api.get<IntegrationView>(`/services/${id}/integration`).then((response) => response.data),
  healthHistory: (id: number, hours = 24) =>
    api
      .get<HealthHistory>(`/services/${id}/health-history`, { params: { hours } })
      .then((response) => response.data),
  createCredential: (id: number, name?: string) =>
    api
      .post<CredentialCreated>(`/services/${id}/credentials`, { name })
      .then((response) => response.data),
  revokeCredential: (id: number, credentialId: number) =>
    api
      .delete(`/services/${id}/credentials/${credentialId}`)
      .then((response) => response.data),
  setIngestion: (id: number, enabled: boolean) =>
    api
      .patch<IntegrationView>(`/services/${id}/ingestion`, { enabled })
      .then((response) => response.data),
}

export const incidentsApi = {
  list: (params: Query) =>
    api.get<PageResponse<IncidentSummary>>('/incidents', { params }).then((response) => response.data),
  get: (id: number) => api.get<IncidentDetail>(`/incidents/${id}`).then((response) => response.data),
  create: (payload: {
    title: string
    description: string
    severity: IncidentSeverity
    serviceId: number
    assigneeId?: number | null
  }) => api.post<IncidentDetail>('/incidents', payload).then((response) => response.data),
  update: (id: number, payload: { title: string; description: string; severity: IncidentSeverity }) =>
    api.put<IncidentDetail>(`/incidents/${id}`, payload).then((response) => response.data),
  updateStatus: (id: number, payload: { status: IncidentStatus; note?: string }) =>
    api.patch<IncidentDetail>(`/incidents/${id}/status`, payload).then((response) => response.data),
  assign: (id: number, assigneeId: number | null) =>
    api.patch<IncidentDetail>(`/incidents/${id}/assign`, { assigneeId }).then((response) => response.data),
  logs: (id: number) =>
    api.get<LogEntry[]>(`/incidents/${id}/logs`).then((response) => response.data),
  evidence: (id: number) =>
    api.get<IncidentEvidenceView[]>(`/incidents/${id}/evidence`).then((response) => response.data),
  investigate: (id: number) =>
    api.post<InvestigationDetail>(`/incidents/${id}/investigate`).then((response) => response.data),
}

export const logsApi = {
  search: (params: Query) =>
    api.get<PageResponse<LogEntry>>('/logs', { params }).then((response) => response.data),
}

export const investigationsApi = {
  list: (params: Query) =>
    api
      .get<PageResponse<InvestigationSummary>>('/investigations', { params })
      .then((response) => response.data),
  get: (id: number) =>
    api.get<InvestigationDetail>(`/investigations/${id}`).then((response) => response.data),
}

export const approvalsApi = {
  list: (params: Query) =>
    api.get<PageResponse<ApprovalSummary>>('/approvals', { params }).then((response) => response.data),
  get: (id: number) =>
    api.get<ApprovalDetail>(`/approvals/${id}`).then((response) => response.data),
  create: (payload: { investigationId: number; actionKey: string; justification?: string }) =>
    api.post<ApprovalSummary>('/approvals', payload).then((response) => response.data),
  approve: (id: number, note?: string) =>
    api
      .post<ApprovalDetail>(`/approvals/${id}/approve`, { note })
      .then((response) => response.data),
  reject: (id: number, reason: string) =>
    api
      .post<ApprovalDetail>(`/approvals/${id}/reject`, { reason })
      .then((response) => response.data),
}

export const executionsApi = {
  list: (params: Query) =>
    api.get<PageResponse<ExecutionSummary>>('/executions', { params }).then((response) => response.data),
  get: (id: number) =>
    api.get<ExecutionSummary>(`/executions/${id}`).then((response) => response.data),
}

export const auditApi = {
  list: (params: Query) =>
    api.get<PageResponse<AuditEntry>>('/audit-logs', { params }).then((response) => response.data),
}

export const usersApi = {
  list: () => api.get<UserSummary[]>('/users').then((response) => response.data),
  engineers: () => api.get<UserSummary[]>('/users/engineers').then((response) => response.data),
  updateRole: (id: number, role: Role) =>
    api.patch<UserSummary>(`/users/${id}/role`, { role }).then((response) => response.data),
  updateStatus: (id: number, active: boolean) =>
    api.patch<UserSummary>(`/users/${id}/status`, { active }).then((response) => response.data),
}

export const toolsApi = {
  list: () => api.get<ToolDescriptor[]>('/agent/tools').then((response) => response.data),
  execute: (key: string, args: Record<string, unknown>) =>
    api
      .post<ToolExecutionResponse>(`/agent/tools/${key}/execute`, { arguments: args })
      .then((response) => response.data),
}

export type { LogSeverity }
