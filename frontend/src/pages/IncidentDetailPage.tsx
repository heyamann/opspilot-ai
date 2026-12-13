import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import {
  ArrowLeft,
  ArrowRight,
  Bot,
  ClipboardList,
  Pencil,
  RefreshCw,
  UserRound,
} from 'lucide-react'
import { incidentsApi, getErrorMessage, usersApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, formatRelative, titleCase } from '../lib/format'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  LoadingBlock,
  Meta,
  Modal,
  PageHeader,
  Select,
  Textarea,
} from '../components/ui'
import {
  IncidentStatusBadge,
  LogSeverityBadge,
  OutcomeBadge,
  SeverityBadge,
} from '../components/status'
import { collectErrors, incidentEditSchema } from '../lib/validation'
import type { IncidentEvidenceView, IncidentStatus } from '../lib/types'

export default function IncidentDetailPage() {
  const { id } = useParams()
  const incidentId = Number(id)
  const navigate = useNavigate()
  const { hasRole } = useAuth()
  const toast = useToast()
  const canWrite = hasRole('ADMIN', 'ENGINEER')

  const { data, loading, error, reload } = useApi(
    () => incidentsApi.get(incidentId),
    `incident-${incidentId}`,
  )
  const logs = useApi(() => incidentsApi.logs(incidentId), `incident-logs-${incidentId}`)
  const evidence = useApi(
    () => incidentsApi.evidence(incidentId),
    `incident-evidence-${incidentId}`,
  )
  const evidenceGroups = groupEvidence(evidence.data ?? [])
  const engineers = useApi(
    () => (canWrite ? usersApi.engineers() : Promise.resolve([])),
    `incident-engineers-${canWrite}`,
  )

  const [nextStatus, setNextStatus] = useState<IncidentStatus | ''>('')
  const [note, setNote] = useState('')
  const [transitioning, setTransitioning] = useState(false)
  const [assignee, setAssignee] = useState('')
  const [assigning, setAssigning] = useState(false)
  const [investigating, setInvestigating] = useState(false)
  const [editOpen, setEditOpen] = useState(false)
  const [editValues, setEditValues] = useState({ title: '', description: '', severity: 'MEDIUM' })
  const [editErrors, setEditErrors] = useState<Record<string, string>>({})
  const [savingEdit, setSavingEdit] = useState(false)

  useEffect(() => {
    if (!data) return
    setNextStatus(data.allowedNextStatuses[0] ?? '')
    setAssignee(data.incident.assignedTo ? String(data.incident.assignedTo.id) : '')
  }, [data])

  if (!Number.isFinite(incidentId)) {
    return <ErrorState message="The incident identifier in the URL is not valid." />
  }

  if (loading && !data) {
    return (
      <div className="space-y-6">
        <PageHeader title="Incident detail" />
        <LoadingBlock rows={6} />
      </div>
    )
  }

  if (error) {
    const notFound = /not found|not_found/i.test(error)
    return (
      <div className="space-y-6">
        <Link to="/incidents" className="inline-flex items-center gap-1.5 text-xs text-mist hover:text-paper">
          <ArrowLeft className="h-3.5 w-3.5" /> Back to incidents
        </Link>
        {notFound ? (
          <EmptyState
            icon={ClipboardList}
            title="Incident not found"
            description={`No incident matches ${incidentId}. It may have been opened in another organization, or the link may be out of date.`}
            action={
              <Link
                to="/incidents"
                className="inline-flex items-center gap-2 rounded-xl bg-ember px-4 py-2.5 text-sm font-medium text-ink-950 transition-colors hover:bg-ember-400"
              >
                Back to incidents
              </Link>
            }
          />
        ) : (
          <ErrorState message={error} onRetry={reload} />
        )}
      </div>
    )
  }

  if (!data) return null
  const { incident, description, allowedNextStatuses, history, investigationCount } = data
  const resolved = incident.status === 'RESOLVED'

  const transition = async () => {
    if (!nextStatus) return
    setTransitioning(true)
    try {
      await incidentsApi.updateStatus(incident.id, {
        status: nextStatus,
        note: note.trim() || undefined,
      })
      toast.success('Incident status updated', `Now ${titleCase(nextStatus)}`)
      setNote('')
      reload()
    } catch (cause) {
      toast.error('Could not update the status', getErrorMessage(cause))
    } finally {
      setTransitioning(false)
    }
  }

  const assign = async () => {
    setAssigning(true)
    try {
      await incidentsApi.assign(incident.id, assignee ? Number(assignee) : null)
      toast.success('Incident assignment updated')
      reload()
    } catch (cause) {
      toast.error('Could not update the assignee', getErrorMessage(cause))
    } finally {
      setAssigning(false)
    }
  }

  const investigate = async () => {
    setInvestigating(true)
    try {
      const result = await incidentsApi.investigate(incident.id)
      toast.success(
        `Investigation complete · ${result.investigation.confidence}% confidence`,
        result.hypotheses.length > 0
          ? result.hypotheses[0].title
          : 'No diagnostic rule matched the available evidence.',
      )
      navigate(`/investigations?id=${result.investigation.id}&incidentId=${incident.id}`)
    } catch (cause) {
      toast.error('Investigation failed', getErrorMessage(cause))
    } finally {
      setInvestigating(false)
    }
  }

  const openEdit = () => {
    setEditValues({ title: incident.title, description, severity: incident.severity })
    setEditErrors({})
    setEditOpen(true)
  }

  const saveEdit = async () => {
    const parsed = incidentEditSchema.safeParse(editValues)
    if (!parsed.success) {
      setEditErrors(collectErrors(parsed))
      return
    }
    setSavingEdit(true)
    try {
      await incidentsApi.update(incident.id, parsed.data)
      toast.success('Incident updated')
      setEditOpen(false)
      reload()
    } catch (cause) {
      toast.error('Could not update the incident', getErrorMessage(cause))
    } finally {
      setSavingEdit(false)
    }
  }

  return (
    <div className="space-y-6">
      <Link to="/incidents" className="inline-flex items-center gap-1.5 text-xs text-mist hover:text-paper">
        <ArrowLeft className="h-3.5 w-3.5" /> Back to incidents
      </Link>

      <PageHeader
        eyebrow={incident.reference}
        title={incident.title}
        description={`${incident.serviceName} · opened ${formatRelative(incident.createdAt)}`}
        actions={
          <>
            <Button size="sm" variant="ghost" icon={RefreshCw} onClick={reload}>
              Refresh
            </Button>
            {canWrite && !resolved && (
              <Button size="sm" variant="secondary" icon={Pencil} onClick={openEdit}>
                Edit incident
              </Button>
            )}
            {canWrite && (
              <Button size="sm" variant="primary" icon={Bot} loading={investigating} onClick={investigate}>
                Run investigation
              </Button>
            )}
          </>
        }
      />

      <div className="flex flex-wrap items-center gap-2">
        <SeverityBadge value={incident.severity} />
        <IncidentStatusBadge value={incident.status} />
        <span className="text-[11px] text-mist">
          Assigned to {incident.assignedTo?.fullName ?? 'nobody'}
        </span>
        {incident.resolvedAt && (
          <span className="text-[11px] text-mist">Resolved {formatDateTime(incident.resolvedAt)}</span>
        )}
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Card title="Impact summary" className="xl:col-span-2">
          <p className="text-sm leading-relaxed text-paper/85">{description}</p>
          <dl className="mt-6 grid gap-5 sm:grid-cols-3">
            <Meta label="Affected service">
              <Link to={`/services/${incident.serviceId}`} className="hover:text-ember-400">
                {incident.serviceName}
              </Link>
            </Meta>
            <Meta label="Created">{formatDateTime(incident.createdAt)}</Meta>
            <Meta label="Last updated">{formatDateTime(incident.updatedAt)}</Meta>
          </dl>
          <div className="mt-5 flex flex-wrap items-center gap-4 border-t border-line pt-4 text-xs">
            <Link to={`/logs?incidentId=${incident.id}`} className="text-paper hover:text-ember-400">
              Related logs →
            </Link>
            <Link to={`/investigations?incidentId=${incident.id}`} className="text-paper hover:text-ember-400">
              Investigations ({investigationCount}) →
            </Link>
            <Link to="/approvals" className="text-paper hover:text-ember-400">
              Approval center →
            </Link>
          </div>
        </Card>

        <div className="space-y-5">
          <Card title="Status transition" description="Only transitions allowed by the state machine are offered.">
            {allowedNextStatuses.length === 0 ? (
              <p className="text-xs leading-relaxed text-mist">
                Resolved incidents are terminal. Create a new incident if the problem recurs.
              </p>
            ) : (
              <div className="space-y-3">
                <Field label="Next status" htmlFor="next-status">
                  <Select
                    id="next-status"
                    value={nextStatus}
                    onChange={(event) => setNextStatus(event.target.value as IncidentStatus)}
                    disabled={!canWrite}
                  >
                    {allowedNextStatuses.map((status) => (
                      <option key={status} value={status}>
                        {titleCase(status)}
                      </option>
                    ))}
                  </Select>
                </Field>
                <Field label="Note" htmlFor="status-note" hint="Optional">
                  <Input
                    id="status-note"
                    placeholder="What changed?"
                    value={note}
                    onChange={(event) => setNote(event.target.value)}
                    disabled={!canWrite}
                  />
                </Field>
                <Button
                  className="w-full"
                  variant="secondary"
                  onClick={transition}
                  loading={transitioning}
                  disabled={!canWrite || !nextStatus}
                >
                  Apply transition
                  <ArrowRight className="h-4 w-4" />
                </Button>
                {!canWrite && <p className="text-[11px] text-mist">Your role has read-only access.</p>}
              </div>
            )}
          </Card>

          <Card title="Assignment" description="Engineers and administrators can be assigned.">
            <div className="space-y-3">
              <Field label="Assigned engineer" htmlFor="assignee">
                <Select
                  id="assignee"
                  value={assignee}
                  onChange={(event) => setAssignee(event.target.value)}
                  disabled={!canWrite}
                >
                  <option value="">Unassigned</option>
                  {(engineers.data ?? []).map((engineer) => (
                    <option key={engineer.id} value={engineer.id}>
                      {engineer.fullName}
                    </option>
                  ))}
                </Select>
              </Field>
              <Button
                className="w-full"
                variant="secondary"
                icon={UserRound}
                onClick={assign}
                loading={assigning}
                disabled={!canWrite}
              >
                Update assignment
              </Button>
            </div>
          </Card>
        </div>
      </div>

      <div className="grid gap-5 xl:grid-cols-2">
        <Card title="Related log events" description="Linked by incident id, newest first." padded={false}>
          {logs.loading && !logs.data ? (
            <div className="p-5">
              <LoadingBlock rows={4} />
            </div>
          ) : logs.error ? (
            <div className="p-5">
              <ErrorState message={logs.error} onRetry={logs.reload} />
            </div>
          ) : !logs.data || logs.data.length === 0 ? (
            <EmptyState
              icon={ClipboardList}
              title="No linked logs"
              description="Logs can be filtered by incident in the log explorer once correlation is available."
            />
          ) : (
            <ul className="max-h-[420px] divide-y divide-line/70 overflow-y-auto">
              {logs.data.map((log) => (
                <li key={log.id} className="px-5 py-3">
                  <div className="flex items-center justify-between gap-3">
                    <div className="flex min-w-0 flex-wrap items-center gap-2">
                      <LogSeverityBadge value={log.severity} />
                      <span className="font-mono text-[10px] text-mist">{log.requestId ?? '—'}</span>
                    </div>
                    <span className="shrink-0 text-[10px] text-mist">{formatRelative(log.occurredAt)}</span>
                  </div>
                  <p className="mt-1.5 break-words font-mono text-[11px] leading-relaxed text-paper/80">
                    {log.message}
                  </p>
                  <details className="group mt-2 rounded-lg border border-line/70 bg-ink-950/40">
                    <summary className="cursor-pointer list-none px-3 py-1.5 text-[10px] text-mist hover:text-paper">
                      Trace detail
                    </summary>
                    <dl className="grid gap-2 border-t border-line/70 px-3 py-2 text-[10px] sm:grid-cols-2">
                      <div className="min-w-0">
                        <dt className="text-mist">Trace</dt>
                        <dd className="break-all font-mono text-paper/85">{log.traceId ?? 'not recorded'}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-mist">Request / span</dt>
                        <dd className="break-all font-mono text-paper/85">{log.requestId ?? 'not recorded'}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-mist">Logger</dt>
                        <dd className="break-all font-mono text-paper/85">{log.logger ?? '—'}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-mist">HTTP / latency</dt>
                        <dd className="font-mono text-paper/85">
                          {log.httpStatus ?? '—'}
                          {log.latencyMs != null ? ` · ${log.latencyMs} ms` : ''}
                        </dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-mist">Event type</dt>
                        <dd className="break-all font-mono text-paper/85">{log.eventType ?? '—'}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-mist">Error code</dt>
                        <dd className="break-all font-mono text-paper/85">{log.errorCode ?? '—'}</dd>
                      </div>
                    </dl>
                  </details>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card title="Incident history" description="Derived from the immutable audit trail." padded={false}>
          {history.length === 0 ? (
            <EmptyState title="No history yet" description="Status changes and assignments appear here." />
          ) : (
            <ol className="divide-y divide-line/70">
              {history.map((entry, index) => (
                <li key={`${entry.action}-${entry.occurredAt}-${index}`} className="flex gap-3 px-5 py-3.5">
                  <span className="mt-1 h-1.5 w-1.5 shrink-0 rounded-full bg-ember/70" />
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <p className="text-xs font-medium text-paper">{titleCase(entry.action)}</p>
                      <OutcomeBadge value={entry.outcome} />
                    </div>
                    <p className="mt-0.5 text-[10px] text-mist">
                      {entry.actorEmail} · {formatDateTime(entry.occurredAt)}
                    </p>
                    {entry.details && <p className="mt-1 text-[11px] leading-relaxed text-mist">{entry.details}</p>}
                  </div>
                </li>
              ))}
            </ol>
          )}
        </Card>
      </div>

      <Card
        title="Investigation evidence"
        description="Every signal recorded by the platform, grouped under the hypothesis it supports."
        padded={false}
        actions={
          <span className="text-[11px] text-mist">
            {evidence.data?.length ?? 0} unique fact{(evidence.data?.length ?? 0) === 1 ? '' : 's'}
            {(evidence.data ?? []).some((item) => item.occurrenceCount > 1) &&
              ` · ${(evidence.data ?? []).reduce((sum, item) => sum + item.occurrenceCount, 0)} observations across runs`}
          </span>
        }
      >
        {evidence.loading && !evidence.data ? (
          <div className="p-5">
            <LoadingBlock rows={4} />
          </div>
        ) : evidence.error ? (
          <div className="p-5">
            <ErrorState message={evidence.error} onRetry={evidence.reload} />
          </div>
        ) : evidenceGroups.length === 0 ? (
          <EmptyState
            icon={ClipboardList}
            title="No evidence stored yet"
            description="Evidence appears here after an investigation runs. Each row is a recorded fact; the hypothesis is inferred from it."
          />
        ) : (
          <div className="divide-y divide-line/70">
            {evidenceGroups.map((group) => (
              <section key={group.ruleKey} className="px-5 py-4">
                <header className="flex flex-wrap items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="overline">Inferred hypothesis</p>
                    <h3 className="mt-1 truncate text-sm font-medium text-paper">
                      {titleCase(group.ruleKey.replaceAll('_', ' '))}
                    </h3>
                  </div>
                  <div className="flex items-center gap-2">
                    <Badge tone="neutral">Inferred</Badge>
                    <Badge tone="accent">{group.confidence}% confidence</Badge>
                  </div>
                </header>

                <ul className="mt-3 space-y-2">
                  {group.items.map((item) => (
                    <li
                      key={item.id}
                      className="rounded-xl border border-line bg-ink-950/40 px-4 py-3"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-2">
                          <Badge tone="success">Observed</Badge>
                          {item.occurrenceCount > 1 && (
                            <Badge tone="neutral">seen in {item.occurrenceCount} runs</Badge>
                          )}
                          <span className="font-mono text-[10px] text-mist">
                            {item.type.replaceAll('_', ' ')}
                          </span>
                        </div>
                        <span className="text-[10px] text-mist">
                          {formatDateTime(item.observedAt)} · weight {item.weight}
                        </span>
                      </div>
                      <p className="mt-2 text-[12px] leading-relaxed text-paper/85">{item.description}</p>
                      <p className="mt-1.5 font-mono text-[10px] text-mist">
                        source: {item.source}
                        {item.referenceId ? ` · ref ${item.referenceId}` : ''}
                        {` · investigation #${item.investigationId}`}
                      </p>
                    </li>
                  ))}
                </ul>
              </section>
            ))}
          </div>
        )}
      </Card>

      {investigationCount > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-line bg-ink-900/50 px-5 py-4">
          <p className="text-xs text-mist">
            This incident has {investigationCount} recorded investigation{investigationCount === 1 ? '' : 's'}.
          </p>
          <Link
            to={`/investigations?incidentId=${incident.id}`}
            className="inline-flex items-center gap-1 text-xs text-paper underline decoration-ember/50 underline-offset-4"
          >
            Open the investigation workspace <ArrowRight className="h-3 w-3" />
          </Link>
        </div>
      )}

      <Modal
        open={editOpen}
        onClose={() => setEditOpen(false)}
        title="Edit incident"
        description="Resolved incidents are immutable. This update is written to the audit trail."
        footer={
          <>
            <Button variant="ghost" onClick={() => setEditOpen(false)} disabled={savingEdit}>
              Cancel
            </Button>
            <Button variant="primary" onClick={saveEdit} loading={savingEdit}>
              Save incident
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          <Field label="Title" htmlFor="edit-title" error={editErrors.title} required>
            <Input
              id="edit-title"
              value={editValues.title}
              onChange={(event) => setEditValues((current) => ({ ...current, title: event.target.value }))}
            />
          </Field>
          <Field label="Description" htmlFor="edit-description" error={editErrors.description} required>
            <Textarea
              id="edit-description"
              value={editValues.description}
              onChange={(event) =>
                setEditValues((current) => ({ ...current, description: event.target.value }))
              }
            />
          </Field>
          <Field label="Severity" htmlFor="edit-severity" error={editErrors.severity} required>
            <Select
              id="edit-severity"
              value={editValues.severity}
              onChange={(event) =>
                setEditValues((current) => ({ ...current, severity: event.target.value }))
              }
            >
              <option value="LOW">Low</option>
              <option value="MEDIUM">Medium</option>
              <option value="HIGH">High</option>
              <option value="CRITICAL">Critical</option>
            </Select>
          </Field>
        </div>
      </Modal>
    </div>
  )
}

type EvidenceGroup = {
  ruleKey: string
  confidence: number
  items: IncidentEvidenceView[]
}

/** Groups flattened, weight-sorted evidence rows under the hypothesis they support. */
function groupEvidence(rows: IncidentEvidenceView[]): EvidenceGroup[] {
  const groups = new Map<string, IncidentEvidenceView[]>()
  for (const row of rows) {
    const existing = groups.get(row.ruleKey)
    if (existing) {
      existing.push(row)
    } else {
      groups.set(row.ruleKey, [row])
    }
  }
  return Array.from(groups, ([ruleKey, items]) => ({
    ruleKey,
    confidence: items.reduce((max, item) => Math.max(max, item.hypothesisConfidence), 0),
    items,
  })).sort((left, right) => right.confidence - left.confidence)
}
