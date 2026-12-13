export type Role = 'ADMIN' | 'ENGINEER' | 'VIEWER'
export type HealthStatus = 'HEALTHY' | 'DEGRADED' | 'DOWN' | 'MAINTENANCE'
export type ServiceEnvironment = 'PRODUCTION' | 'STAGING' | 'DEVELOPMENT'
export type DependencyType = 'SYNC' | 'ASYNC' | 'DATABASE' | 'CACHE'
export type IncidentSeverity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'
export type IncidentStatus = 'OPEN' | 'INVESTIGATING' | 'MITIGATING' | 'RESOLVED'
export type LogSeverity = 'DEBUG' | 'INFO' | 'WARN' | 'ERROR' | 'FATAL'
export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH'
export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED'
export type ExecutionStatus = 'SUCCEEDED' | 'FAILED'
export type InvestigationStatus = 'COMPLETED' | 'FAILED'
export type EvidenceType =
  | 'LOG_PATTERN'
  | 'HISTORICAL_INCIDENT'
  | 'SERVICE_DEPENDENCY'
  | 'SERVICE_HEALTH'
  | 'METRIC'
export type AuditOutcome = 'SUCCESS' | 'FAILURE' | 'DENIED'

export interface PageResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  last: boolean
}

export interface ApiErrorBody {
  timestamp: string
  status: number
  code: string
  message: string
  path: string
  details?: Record<string, string>
  requestId?: string
}

export interface OrganizationView {
  id: number
  name: string
  slug: string
  description?: string | null
  archived: boolean
  memberCount: number
  serviceCount: number
  createdAt: string
  updatedAt: string
}

export interface OrganizationInvitation {
  id: number
  email: string
  role: Role
  invitedBy: string
  createdAt: string
  expiresAt: string
  accepted: boolean
  revoked: boolean
  expired: boolean
}

export interface InvitationCreated {
  id: number
  email: string
  role: Role
  token: string
  expiresAt: string
  registerPath: string
}

export interface RegistrationStatus {
  bootstrapAvailable: boolean
  invitationRequired: boolean
}

export interface UserSummary {
  id: number
  email: string
  fullName: string
  role: Role
  active: boolean
  lastLoginAt?: string | null
  createdAt?: string
}

export interface AuthResponse {
  accessToken: string
  tokenType: string
  expiresAt: string
  user: UserSummary
}

export interface ServiceSummary {
  id: number
  organizationId?: number
  name: string
  description: string
  environment: ServiceEnvironment
  owningTeam: string
  healthStatus: HealthStatus
  lastHealthCheckAt?: string | null
  lastTelemetryAt?: string | null
  connectionStatus?: string
  archived: boolean
  activeIncidents: number
  createdAt: string
  updatedAt: string
}

export interface DependencyView {
  serviceId: number
  name: string
  healthStatus: HealthStatus
  dependencyType: DependencyType
}

export interface IncidentSummary {
  id: number
  reference: string
  title: string
  severity: IncidentSeverity
  status: IncidentStatus
  serviceId: number
  serviceName: string
  assignedTo?: UserSummary | null
  createdAt: string
  updatedAt: string
  resolvedAt?: string | null
}

export interface LogEntry {
  id: number
  serviceId: number
  serviceName: string
  incidentId?: number | null
  incidentReference?: string | null
  occurredAt: string
  severity: LogSeverity
  message: string
  eventType?: string | null
  httpStatus?: number | null
  latencyMs?: number | null
  requestId?: string | null
  traceId?: string | null
  logger?: string | null
  errorCode?: string | null
}

export interface ServiceDetail {
  service: ServiceSummary
  dependencies: DependencyView[]
  recentIncidents: IncidentSummary[]
  recentLogs: LogEntry[]
  totalIncidents: number
  resolvedIncidents: number
}

export interface HealthCheckResponse {
  serviceId: number
  previousStatus: HealthStatus
  currentStatus: HealthStatus
  rationale: string
  checkedAt: string
  errorCount24h: number
  totalCount24h: number
}

export interface CredentialView {
  id: number
  name: string
  tokenPrefix: string
  createdAt: string
  lastUsedAt?: string | null
  revokedAt?: string | null
  active: boolean
}

export interface CredentialCreated {
  id: number
  name: string
  tokenPrefix: string
  token: string
  createdAt: string
  warning: string
}

export interface IntegrationView {
  service: ServiceSummary
  credentials: CredentialView[]
  lastTelemetryAt?: string | null
  telemetryEvents24h: number
  metricSamples24h: number
  connectionStatus: string
  connectionDetail: string
  lastIngestionErrorAt?: string | null
  lastIngestionError?: string | null
  ingestionEnabled: boolean
  ingestionEndpoint: string
  quickstart: string[]
}

export interface HistoryEntry {
  action: string
  actorEmail: string
  outcome: AuditOutcome
  details?: string | null
  occurredAt: string
}

export interface IncidentDetail {
  incident: IncidentSummary
  description: string
  allowedNextStatuses: IncidentStatus[]
  history: HistoryEntry[]
  comments?: Array<{ id: number; authorName: string; body: string; createdAt: string }>
  timeline?: Array<{ id: number; eventType: string; message: string; occurredAt: string }>
  investigationCount: number
  canReopen?: boolean
}

export interface EvidenceView {
  id: number
  type: EvidenceType
  source: string
  description: string
  weight: number
  referenceId?: string | null
}

/** One stored signal behind an investigation, flattened across a whole incident. */
export interface IncidentEvidenceView {
  id: number
  investigationId: number
  ruleKey: string
  type: EvidenceType
  source: string
  description: string
  weight: number
  hypothesisConfidence: number
  referenceId?: string | null
  observedAt: string
  /** How many investigation runs observed this same stored fact. */
  occurrenceCount: number
}

export interface HealthPoint {
  occurredAt: string
  value: number
}

export interface HealthSeries {
  metricName: string
  unit?: string | null
  points: HealthPoint[]
}

export interface HealthHistory {
  serviceId: number
  serviceName: string
  healthStatus: HealthStatus
  from: string
  to: string
  windowHours: number
  sampleCount: number
  /** Seeded demo points. Real telemetry is never counted here. */
  syntheticSampleCount: number
  series: HealthSeries[]
}

export interface HypothesisView {
  ruleKey: string
  title: string
  explanation: string
  confidence: number
  evidence: EvidenceView[]
}

export interface RecommendationView {
  actionKey: string
  actionLabel: string
  riskLevel: RiskLevel
  rationale: string
  approvalId?: number | null
  approvalStatus?: ApprovalStatus | null
}

export interface InvestigationSummary {
  id: number
  incidentId: number
  incidentReference: string
  incidentTitle: string
  status: InvestigationStatus
  engine: string
  confidence: number
  summary: string
  initiatedBy: string
  startedAt: string
  completedAt?: string | null
  durationMs?: number | null
  createdAt: string
}

export interface InvestigationDetail {
  investigation: InvestigationSummary
  hypotheses: HypothesisView[]
  recommendations: RecommendationView[]
  approvals: ApprovalSummary[]
}

export interface ExecutionSummary {
  id: number
  approvalId: number
  incidentReference: string
  actionKey: string
  actionLabel: string
  status: ExecutionStatus
  outcome: string
  executedBy: string
  startedAt: string
  completedAt?: string | null
  durationMs?: number | null
}

export interface ApprovalSummary {
  id: number
  incidentId: number
  incidentReference: string
  investigationId: number
  actionKey: string
  actionLabel: string
  riskLevel: RiskLevel
  status: ApprovalStatus
  requestedById: number
  requestedBy: string
  requestedAt: string
  expiresAt: string
  reviewedById?: number | null
  reviewedBy?: string | null
  decidedAt?: string | null
  decisionReason?: string | null
  executionId?: number | null
  executionStatus?: ExecutionStatus | null
}

export interface ApprovalDetail {
  approval: ApprovalSummary
  parameters: Record<string, unknown>
  investigationConfidence: number
  executions: ExecutionSummary[]
}

export interface AuditEntry {
  id: number
  actorId?: number | null
  actorEmail: string
  action: string
  entityType: string
  entityId?: string | null
  outcome: AuditOutcome
  details?: string | null
  ipAddress?: string | null
  createdAt: string
}

export interface DashboardSummary {
  totalServices: number
  healthyServices: number
  degradedServices: number
  downServices: number
  activeIncidents: number
  criticalIncidents: number
  resolvedIncidents: number
  averageResolutionMinutes?: number | null
  pendingApprovals: number
  recentActivity: AuditEntry[]
}

export interface HealthSlice {
  status: HealthStatus
  count: number
}

export interface SeveritySlice {
  severity: IncidentSeverity
  count: number
}

export interface TrendPoint {
  date: string
  created: number
  resolved: number
}

export interface DashboardMetrics {
  healthDistribution: HealthSlice[]
  severityBreakdown: SeveritySlice[]
  incidentTrend: TrendPoint[]
  averageResolutionMinutes?: number | null
  investigationsLast7Days: number
}

export interface ToolPropertySchema {
  type: string
  description?: string
  minimum?: number
  maximum?: number
}

export interface ToolDescriptor {
  key: string
  name: string
  description: string
  allowedRoles: Role[]
  inputSchema: {
    type: string
    required?: string[]
    properties?: Record<string, ToolPropertySchema>
  }
  simulation: boolean
}

export interface ToolExecutionResponse {
  toolKey: string
  executedAt: string
  durationMs: number
  output: Record<string, unknown>
}
