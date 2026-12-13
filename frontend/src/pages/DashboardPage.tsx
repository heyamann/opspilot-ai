import { Link, useNavigate } from 'react-router-dom'
import {
  Activity,
  Bot,
  ClipboardCheck,
  Clock,
  Plus,
  RefreshCw,
  Server,
  Siren,
  TriangleAlert,
} from 'lucide-react'
import { dashboardApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDuration, formatRelative, titleCase } from '../lib/format'
import { Button, Card, ErrorState, LoadingBlock, PageHeader, StatCard } from '../components/ui'
import { HealthDistributionChart, IncidentTrendChart } from '../components/charts'
import { OutcomeBadge, SeverityBadge } from '../components/status'
import { useAuth } from '../context/AuthContext'

export default function DashboardPage() {
  const navigate = useNavigate()
  const { hasRole } = useAuth()
  const canWrite = hasRole('ADMIN', 'ENGINEER')
  const { data, loading, error, reload } = useApi(
    () => Promise.all([dashboardApi.summary(), dashboardApi.metrics()]),
    'dashboard',
  )

  if (loading && !data) {
    return (
      <div className="space-y-6">
        <PageHeader eyebrow="Operations overview" title="Control center" />
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
          {Array.from({ length: 5 }).map((_, index) => (
            <div key={index} className="h-32 animate-pulse rounded-2xl border border-line bg-ink-900/60" />
          ))}
        </div>
        <LoadingBlock rows={5} />
      </div>
    )
  }

  if (error) {
    return (
      <div className="space-y-6">
        <PageHeader eyebrow="Operations overview" title="Control center" />
        <ErrorState message={error} onRetry={reload} />
      </div>
    )
  }

  if (!data) return null
  const [summary, metrics] = data

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Operations overview"
        title="Control center"
        description="Live aggregates from the OpsPilot API. All services, logs and incidents are simulated demonstration data."
        actions={
          <>
            <Button size="sm" variant="ghost" icon={RefreshCw} onClick={reload}>
              Refresh
            </Button>
            {canWrite ? (
              <>
                <Button size="sm" variant="secondary" icon={Plus} onClick={() => navigate('/incidents')}>
                  Open incident
                </Button>
                <Button size="sm" variant="primary" icon={Bot} onClick={() => navigate('/investigations')}>
                  Investigate
                </Button>
              </>
            ) : (
              <Button size="sm" variant="secondary" icon={Activity} onClick={() => navigate('/incidents')}>
                View incidents
              </Button>
            )}
          </>
        }
      />

      {summary.criticalIncidents > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-ember/30 bg-ember/[0.06] px-5 py-4">
          <div className="flex items-center gap-3">
            <TriangleAlert className="h-4 w-4 text-ember" />
            <p className="text-sm text-paper">
              <span className="font-medium">{summary.criticalIncidents} critical</span> active incident
              {summary.criticalIncidents === 1 ? '' : 's'} need attention.
            </p>
          </div>
          <Link
            to="/incidents?severity=CRITICAL"
            className="text-xs text-ember-400 underline decoration-ember/40 underline-offset-4 hover:text-ember"
          >
            Review critical incidents
          </Link>
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
        <StatCard
          label="Total services"
          value={summary.totalServices}
          icon={Server}
          hint={`${summary.healthyServices} healthy · ${summary.degradedServices} degraded · ${summary.downServices} down`}
        />
        <StatCard
          label="Active incidents"
          value={summary.activeIncidents}
          icon={Siren}
          hint={`${summary.criticalIncidents} critical`}
          accent={summary.criticalIncidents > 0}
        />
        <StatCard
          label="Resolved incidents"
          value={summary.resolvedIncidents}
          icon={Activity}
          hint="All time"
        />
        <StatCard
          label="Mean resolution"
          value={formatDuration(summary.averageResolutionMinutes)}
          icon={Clock}
          hint="Resolved incidents only"
        />
        <StatCard
          label="Pending approvals"
          value={summary.pendingApprovals}
          icon={ClipboardCheck}
          hint="Awaiting an independent reviewer"
        />
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Card
          title="Incident trend"
          description="Incidents opened and resolved over the last 14 days."
          className="xl:col-span-2"
          actions={<span className="overline">{metrics.investigationsLast7Days} investigations / 7d</span>}
        >
          <IncidentTrendChart data={metrics.incidentTrend} />
        </Card>

        <Card title="Service health" description="Current simulated health distribution.">
          <HealthDistributionChart data={metrics.healthDistribution} />
          <div className="mt-3 border-t border-line pt-3">
            <Link to="/services" className="text-xs text-mist transition-colors hover:text-paper">
              Open the service catalog →
            </Link>
          </div>
        </Card>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Card
          title="Recent activity"
          description="Newest audit records across the platform."
          className="min-w-0 xl:col-span-2"
          padded={false}
        >
          {summary.recentActivity.length === 0 ? (
            <p className="px-5 py-10 text-center text-xs text-mist">No audit activity recorded yet.</p>
          ) : (
            <ul className="divide-y divide-line/70">
              {summary.recentActivity.map((entry) => (
                <li key={entry.id} className="flex min-w-0 items-start justify-between gap-4 px-5 py-3.5">
                  <div className="min-w-0 flex-1 break-words">
                    <p className="text-xs font-medium text-paper">{titleCase(entry.action)}</p>
                    <p className="mt-1 break-words text-[11px] text-mist">
                      {entry.actorEmail}
                      {entry.details ? ` · ${entry.details}` : ''}
                    </p>
                  </div>
                  <div className="flex shrink-0 flex-col items-end gap-1.5">
                    <OutcomeBadge value={entry.outcome} />
                    <span className="text-[10px] text-mist">{formatRelative(entry.createdAt)}</span>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card
          title="Active incidents by severity"
          description="Current exposure across open work."
          className="min-w-0"
        >
          <div className="space-y-3">
            {metrics.severityBreakdown.map((slice) => {
              const total = metrics.severityBreakdown.reduce((sum, item) => sum + item.count, 0)
              const width = total === 0 ? 0 : Math.round((slice.count / total) * 100)
              return (
                <div key={slice.severity}>
                  <div className="mb-1.5 flex items-center justify-between gap-3">
                    <SeverityBadge value={slice.severity} />
                    <span className="font-mono text-xs text-paper">{slice.count}</span>
                  </div>
                  <div className="h-1 overflow-hidden rounded-full bg-ink-700">
                    <div className="h-full rounded-full bg-ember/70" style={{ width: `${width}%` }} />
                  </div>
                </div>
              )
            })}
          </div>
          <div className="mt-5 border-t border-line pt-4">
            <Link to="/approvals" className="text-xs text-mist transition-colors hover:text-paper">
              Review pending approvals →
            </Link>
          </div>
        </Card>
      </div>
    </div>
  )
}
