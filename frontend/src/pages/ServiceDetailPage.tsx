import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { Archive, ArrowLeft, ArrowUpRight, Pencil, RefreshCw, Stethoscope } from 'lucide-react'
import { servicesApi, getErrorMessage } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, formatRelative, titleCase } from '../lib/format'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import {
  Button,
  Card,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Field,
  LoadingBlock,
  Meta,
  PageHeader,
  Select,
} from '../components/ui'
import { MetricHistoryChart } from '../components/charts'
import {
  DependencyTypeBadge,
  EnvironmentBadge,
  HealthBadge,
  IncidentStatusBadge,
  LogSeverityBadge,
  SeverityBadge,
} from '../components/status'
import { ServiceFormModal } from '../components/ServiceFormModal'
import type { HealthCheckResponse } from '../lib/types'

export default function ServiceDetailPage() {
  const { id } = useParams()
  const serviceId = Number(id)
  const { hasRole } = useAuth()
  const toast = useToast()

  const { data, loading, error, reload } = useApi(
    () => servicesApi.get(serviceId),
    `service-${serviceId}`,
  )
  const history = useApi(
    () => servicesApi.healthHistory(serviceId, 24),
    `service-health-history-${serviceId}`,
  )
  const [metricName, setMetricName] = useState('')
  const series = history.data?.series ?? []
  const selectedSeries = series.find((entry) => entry.metricName === metricName) ?? series[0]
  const [editOpen, setEditOpen] = useState(false)
  const [archiveOpen, setArchiveOpen] = useState(false)
  const [archiving, setArchiving] = useState(false)
  const [checking, setChecking] = useState(false)
  const [healthResult, setHealthResult] = useState<HealthCheckResponse | null>(null)

  if (!Number.isFinite(serviceId)) {
    return <ErrorState message="The service identifier in the URL is not valid." />
  }

  if (loading && !data) {
    return (
      <div className="space-y-6">
        <PageHeader title="Service detail" />
        <LoadingBlock rows={6} />
      </div>
    )
  }

  if (error) {
    return (
      <div className="space-y-6">
        <Link to="/services" className="inline-flex items-center gap-1.5 text-xs text-mist hover:text-paper">
          <ArrowLeft className="h-3.5 w-3.5" /> Back to services
        </Link>
        <ErrorState message={error} onRetry={reload} />
      </div>
    )
  }

  if (!data) return null
  const { service, dependencies, recentIncidents, recentLogs, totalIncidents, resolvedIncidents } = data

  const runHealthCheck = async () => {
    setChecking(true)
    try {
      const result = await servicesApi.healthCheck(service.id)
      setHealthResult(result)
      toast.success(`Health check complete: ${titleCase(result.currentStatus)}`, result.rationale)
      reload()
    } catch (cause) {
      toast.error('Health check failed', getErrorMessage(cause))
    } finally {
      setChecking(false)
    }
  }

  const archive = async () => {
    setArchiving(true)
    try {
      await servicesApi.archive(service.id)
      toast.success('Service archived', 'Archived services are hidden from the default catalog view.')
      setArchiveOpen(false)
      reload()
    } catch (cause) {
      toast.error('Could not archive the service', getErrorMessage(cause))
    } finally {
      setArchiving(false)
    }
  }

  return (
    <div className="space-y-6">
      <Link to="/services" className="inline-flex items-center gap-1.5 text-xs text-mist hover:text-paper">
        <ArrowLeft className="h-3.5 w-3.5" /> Back to services
      </Link>

      <PageHeader
        eyebrow={service.owningTeam}
        title={service.name}
        description={service.description}
        actions={
          <>
            <Button
              size="sm"
              variant="ghost"
              icon={RefreshCw}
              onClick={reload}
              aria-label="Refresh service"
            >
              Refresh
            </Button>
            {hasRole('ADMIN', 'ENGINEER') && !service.archived && (
              <Button size="sm" variant="secondary" icon={Stethoscope} loading={checking} onClick={runHealthCheck}>
                Run health check
              </Button>
            )}
            {hasRole('ADMIN') && (
              <Button size="sm" variant="secondary" icon={Pencil} onClick={() => setEditOpen(true)}>
                Edit
              </Button>
            )}
            {hasRole('ADMIN') && !service.archived && (
              <Button size="sm" variant="danger" icon={Archive} onClick={() => setArchiveOpen(true)}>
                Archive
              </Button>
            )}
          </>
        }
      />

      <div className="flex flex-wrap items-center gap-2">
        <HealthBadge value={service.healthStatus} />
        <EnvironmentBadge value={service.environment} />
        {service.archived && <span className="text-[11px] text-mist">Archived</span>}
        <span className="text-[11px] text-mist">Updated {formatRelative(service.updatedAt)}</span>
      </div>

      {healthResult && (
        <div className="rounded-xl border border-line bg-ink-900/70 px-5 py-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-sm text-paper">
              Health check: {titleCase(healthResult.previousStatus)} → {titleCase(healthResult.currentStatus)}
            </p>
            <span className="font-mono text-[11px] text-mist">
              {healthResult.errorCount24h} errors / {healthResult.totalCount24h} events (24h)
            </span>
          </div>
          <p className="mt-1.5 text-xs leading-relaxed text-mist">{healthResult.rationale}</p>
        </div>
      )}

      <div className="grid gap-5 xl:grid-cols-3">
        <Card title="Service record" className="xl:col-span-2">
          <dl className="grid gap-5 sm:grid-cols-3">
            <Meta label="Environment">{titleCase(service.environment)}</Meta>
            <Meta label="Owning team">{service.owningTeam}</Meta>
            <Meta label="Last health check">{formatDateTime(service.lastHealthCheckAt)}</Meta>
            <Meta label="Created">{formatDateTime(service.createdAt)}</Meta>
            <Meta label="Total incidents">{totalIncidents}</Meta>
            <Meta label="Resolved incidents">{resolvedIncidents}</Meta>
          </dl>
        </Card>

        <Card title="Declared dependencies" description="Used by the investigation engine as evidence.">
          {dependencies.length === 0 ? (
            <p className="text-xs text-mist">No dependencies declared for this service.</p>
          ) : (
            <ul className="space-y-2.5">
              {dependencies.map((dependency) => (
                <li key={dependency.serviceId} className="flex items-center justify-between gap-2">
                  <Link
                    to={`/services/${dependency.serviceId}`}
                    className="truncate text-xs text-paper hover:text-ember-400"
                  >
                    {dependency.name}
                  </Link>
                  <div className="flex shrink-0 items-center gap-1.5">
                    <DependencyTypeBadge value={dependency.dependencyType} />
                    <HealthBadge value={dependency.healthStatus} />
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <Card
        title="Health history"
        description={
          history.data
            ? `${history.data.sampleCount} stored metric samples over the last ${history.data.windowHours} hours${
                history.data.syntheticSampleCount > 0
                  ? `, including ${history.data.syntheticSampleCount} seeded demo points (simulated, not live telemetry)`
                  : ''
              }.`
            : 'Metric samples ingested from this service over the last 24 hours.'
        }
        actions={
          series.length > 0 ? (
            <Field label="Metric" htmlFor="health-metric" className="w-56">
              <Select
                id="health-metric"
                value={selectedSeries?.metricName ?? ''}
                onChange={(event) => setMetricName(event.target.value)}
              >
                {series.map((entry) => (
                  <option key={entry.metricName} value={entry.metricName}>
                    {entry.metricName}
                  </option>
                ))}
              </Select>
            </Field>
          ) : undefined
        }
      >
        {history.loading && !history.data ? (
          <LoadingBlock rows={4} />
        ) : history.error ? (
          <ErrorState message={history.error} onRetry={history.reload} />
        ) : !selectedSeries || selectedSeries.points.length === 0 ? (
          <EmptyState
            title="No metric samples yet"
            description="Point the sample service (or any agent) at this service's ingestion credential to see real telemetry here."
            icon={Stethoscope}
          />
        ) : (
          <div>
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <p className="font-mono text-[11px] text-mist">
                {selectedSeries.metricName}
                {selectedSeries.unit ? ` · ${selectedSeries.unit}` : ''}
              </p>
              <p className="text-[11px] text-mist">
                {selectedSeries.points.length} point{selectedSeries.points.length === 1 ? '' : 's'}
                {history.data && history.data.syntheticSampleCount > 0 && (
                  <span className="ml-2 rounded-full border border-line px-2 py-0.5 text-[10px] text-mist">
                    Demo data
                  </span>
                )}
              </p>
            </div>
            <MetricHistoryChart
              points={selectedSeries.points}
              unit={selectedSeries.unit}
              metricName={selectedSeries.metricName}
            />
          </div>
        )}
      </Card>

      <div className="grid gap-5 xl:grid-cols-2">
        <Card title="Recent incidents" padded={false}>
          {recentIncidents.length === 0 ? (
            <EmptyState title="No incidents recorded" description="This service has no incident history yet." />
          ) : (
            <ul className="divide-y divide-line/70">
              {recentIncidents.map((incident) => (
                <li key={incident.id}>
                  <Link
                    to={`/incidents/${incident.id}`}
                    className="flex items-center justify-between gap-3 px-5 py-3.5 transition-colors hover:bg-ink-800/50"
                  >
                    <div className="min-w-0">
                      <p className="truncate text-xs font-medium text-paper">{incident.title}</p>
                      <p className="mt-0.5 font-mono text-[10px] text-mist">
                        {incident.reference} · {formatRelative(incident.createdAt)}
                      </p>
                    </div>
                    <div className="flex shrink-0 items-center gap-1.5">
                      <SeverityBadge value={incident.severity} />
                      <IncidentStatusBadge value={incident.status} />
                    </div>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card title="Recent log events" padded={false}>
          {recentLogs.length === 0 ? (
            <EmptyState title="No log events" description="No application logs have been stored for this service." />
          ) : (
            <ul className="divide-y divide-line/70">
              {recentLogs.map((log) => (
                <li key={log.id} className="px-5 py-3.5">
                  <div className="flex items-center justify-between gap-3">
                    <div className="flex items-center gap-2">
                      <LogSeverityBadge value={log.severity} />
                      <span className="font-mono text-[10px] text-mist">{log.requestId ?? 'no-request-id'}</span>
                    </div>
                    <span className="text-[10px] text-mist">{formatRelative(log.occurredAt)}</span>
                  </div>
                  <p className="mt-1.5 line-clamp-2 font-mono text-[11px] leading-relaxed text-paper/80">
                    {log.message}
                  </p>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-line bg-ink-900/50 px-5 py-4">
        <p className="text-xs text-mist">Inspect the full log stream or open an investigation for this service.</p>
        <div className="flex gap-2">
          <Link
            to={`/logs?serviceId=${service.id}`}
            className="inline-flex items-center gap-1 text-xs text-paper underline decoration-ember/50 underline-offset-4"
          >
            Open log explorer <ArrowUpRight className="h-3 w-3" />
          </Link>
          <Link
            to={`/incidents?serviceId=${service.id}`}
            className="inline-flex items-center gap-1 text-xs text-paper underline decoration-ember/50 underline-offset-4"
          >
            Incidents for this service <ArrowUpRight className="h-3 w-3" />
          </Link>
        </div>
      </div>

      <ServiceFormModal
        open={editOpen}
        onClose={() => setEditOpen(false)}
        initial={service}
        onSaved={() => {
          setEditOpen(false)
          reload()
        }}
      />

      <ConfirmDialog
        open={archiveOpen}
        onClose={() => setArchiveOpen(false)}
        onConfirm={archive}
        title="Archive this service?"
        description={`${service.name} will be hidden from the default catalog. Existing incidents, logs and audit history are retained.`}
        confirmLabel="Archive service"
        destructive
        loading={archiving}
      />
    </div>
  )
}
