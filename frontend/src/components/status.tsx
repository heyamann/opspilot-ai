import { Badge } from './ui'
import type {
  ApprovalStatus,
  AuditOutcome,
  ExecutionStatus,
  HealthStatus,
  IncidentSeverity,
  IncidentStatus,
  InvestigationStatus,
  LogSeverity,
  RiskLevel,
  Role,
  ServiceEnvironment,
  DependencyType,
} from '../lib/types'
import { titleCase } from '../lib/format'

type Tone = 'neutral' | 'success' | 'warning' | 'danger' | 'accent'

const healthTones: Record<HealthStatus, Tone> = {
  HEALTHY: 'success',
  DEGRADED: 'warning',
  DOWN: 'danger',
  MAINTENANCE: 'neutral',
}

export function HealthBadge({ value }: { value: HealthStatus }) {
  return (
    <Badge tone={healthTones[value]} dot>
      {titleCase(value)}
    </Badge>
  )
}

const severityTones: Record<IncidentSeverity, Tone> = {
  LOW: 'neutral',
  MEDIUM: 'warning',
  HIGH: 'accent',
  CRITICAL: 'danger',
}

export function SeverityBadge({ value }: { value: IncidentSeverity }) {
  return <Badge tone={severityTones[value]}>{titleCase(value)}</Badge>
}

const incidentTones: Record<IncidentStatus, Tone> = {
  OPEN: 'danger',
  INVESTIGATING: 'warning',
  MITIGATING: 'accent',
  RESOLVED: 'success',
}

export function IncidentStatusBadge({ value }: { value: IncidentStatus }) {
  return (
    <Badge tone={incidentTones[value]} dot>
      {titleCase(value)}
    </Badge>
  )
}

const riskTones: Record<RiskLevel, Tone> = {
  LOW: 'neutral',
  MEDIUM: 'warning',
  HIGH: 'danger',
}

export function RiskBadge({ value }: { value: RiskLevel }) {
  return <Badge tone={riskTones[value]}>{titleCase(value)} risk</Badge>
}

const approvalTones: Record<ApprovalStatus, Tone> = {
  PENDING: 'warning',
  APPROVED: 'success',
  REJECTED: 'danger',
  EXPIRED: 'neutral',
}

export function ApprovalStatusBadge({ value }: { value: ApprovalStatus }) {
  return (
    <Badge tone={approvalTones[value]} dot>
      {titleCase(value)}
    </Badge>
  )
}

const executionTones: Record<ExecutionStatus, Tone> = {
  SUCCEEDED: 'success',
  FAILED: 'danger',
}

export function ExecutionStatusBadge({ value }: { value: ExecutionStatus }) {
  return <Badge tone={executionTones[value]}>{titleCase(value)}</Badge>
}

const investigationTones: Record<InvestigationStatus, Tone> = {
  COMPLETED: 'success',
  FAILED: 'danger',
}

export function InvestigationStatusBadge({ value }: { value: InvestigationStatus }) {
  return <Badge tone={investigationTones[value]}>{titleCase(value)}</Badge>
}

const logTones: Record<LogSeverity, Tone> = {
  DEBUG: 'neutral',
  INFO: 'neutral',
  WARN: 'warning',
  ERROR: 'danger',
  FATAL: 'danger',
}

export function LogSeverityBadge({ value }: { value: LogSeverity }) {
  return <Badge tone={logTones[value]}>{value}</Badge>
}

const outcomeTones: Record<AuditOutcome, Tone> = {
  SUCCESS: 'success',
  FAILURE: 'warning',
  DENIED: 'danger',
}

export function OutcomeBadge({ value }: { value: AuditOutcome }) {
  return <Badge tone={outcomeTones[value]}>{titleCase(value)}</Badge>
}

const environmentTones: Record<ServiceEnvironment, Tone> = {
  PRODUCTION: 'accent',
  STAGING: 'warning',
  DEVELOPMENT: 'neutral',
}

export function EnvironmentBadge({ value }: { value: ServiceEnvironment }) {
  return <Badge tone={environmentTones[value]}>{titleCase(value)}</Badge>
}

const roleTones: Record<Role, Tone> = {
  ADMIN: 'accent',
  ENGINEER: 'success',
  VIEWER: 'neutral',
}

export function RoleBadge({ value }: { value: Role }) {
  return <Badge tone={roleTones[value]}>{titleCase(value)}</Badge>
}

export function DependencyTypeBadge({ value }: { value: DependencyType }) {
  return <Badge tone="neutral">{value}</Badge>
}
