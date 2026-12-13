import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import {
  Bot,
  ChevronRight,
  ClipboardCheck,
  ExternalLink,
  Gauge,
  Play,
  Plus,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  Terminal,
  Wrench,
} from 'lucide-react'
import {
  approvalsApi,
  getErrorMessage,
  incidentsApi,
  investigationsApi,
  toolsApi,
} from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, formatMs, formatRelative, titleCase } from '../lib/format'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import {
  Badge,
  Button,
  Card,
  ConfidenceBar,
  EmptyState,
  ErrorState,
  Field,
  Input,
  JsonBlock,
  LoadingBlock,
  Modal,
  PageHeader,
  Select,
  Textarea,
  cx,
} from '../components/ui'
import {
  ApprovalStatusBadge,
  InvestigationStatusBadge,
  RiskBadge,
} from '../components/status'
import type { RecommendationView, ToolDescriptor } from '../lib/types'

export default function InvestigationsPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const { user, hasRole } = useAuth()
  const toast = useToast()
  const canWrite = hasRole('ADMIN', 'ENGINEER')

  const incidentFilter = searchParams.get('incidentId') ?? ''
  const requestedId = Number(searchParams.get('id'))
  const [selectedId, setSelectedId] = useState<number | null>(
    Number.isFinite(requestedId) && requestedId > 0 ? requestedId : null,
  )
  const [page, setPage] = useState(0)
  const [runOpen, setRunOpen] = useState(false)
  const [runIncidentId, setRunIncidentId] = useState('')
  const [running, setRunning] = useState(false)

  const list = useApi(
    () =>
      investigationsApi.list({
        incidentId: incidentFilter || undefined,
        page,
        size: 25,
        sort: 'createdAt,desc',
      }),
    JSON.stringify([incidentFilter, page]),
  )

  const detail = useApi(
    () => (selectedId ? investigationsApi.get(selectedId) : Promise.resolve(null)),
    `investigation-${selectedId ?? 'none'}`,
  )

  const incidentOptions = useApi(
    () =>
      runOpen
        ? incidentsApi.list({ size: 50, sort: 'createdAt,desc' })
        : Promise.resolve(null),
    `investigation-incidents-${runOpen}`,
  )

  const tools = useApi(() => toolsApi.list(), 'agent-tools')

  const [approvalTarget, setApprovalTarget] = useState<RecommendationView | null>(null)
  const [justification, setJustification] = useState('')
  const [requesting, setRequesting] = useState(false)

  const [activeTool, setActiveTool] = useState<ToolDescriptor | null>(null)
  const [toolArgs, setToolArgs] = useState<Record<string, string>>({})
  const [toolError, setToolError] = useState<string | null>(null)
  const [toolResult, setToolResult] = useState<Awaited<ReturnType<typeof toolsApi.execute>> | null>(null)
  const [toolRunning, setToolRunning] = useState(false)

  useEffect(() => {
    if (selectedId || !list.data || list.data.content.length === 0) return
    setSelectedId(list.data.content[0].id)
  }, [list.data, selectedId])

  useEffect(() => {
    if (!runOpen) return
    const options = incidentOptions.data?.content ?? []
    if (options.length > 0) {
      setRunIncidentId((current) => current || String(options[0].id))
    }
  }, [runOpen, incidentOptions.data])

  const selectInvestigation = (id: number) => {
    setSelectedId(id)
    const next = new URLSearchParams(searchParams)
    next.set('id', String(id))
    setSearchParams(next, { replace: true })
  }

  const runInvestigation = async () => {
    if (!runIncidentId) return
    setRunning(true)
    try {
      const result = await incidentsApi.investigate(Number(runIncidentId))
      const next = new URLSearchParams(searchParams)
      next.set('id', String(result.investigation.id))
      next.set('incidentId', String(result.investigation.incidentId))
      setSearchParams(next, { replace: true })
      setSelectedId(result.investigation.id)
      setRunOpen(false)
      setPage(0)
      list.reload()
      toast.success(
        `Investigation complete · ${result.investigation.confidence}% confidence`,
        result.hypotheses.length > 0
          ? `${result.hypotheses.length} hypothesis${result.hypotheses.length === 1 ? '' : 'es'} with cited evidence`
          : 'No diagnostic rule matched the available evidence.',
      )
    } catch (cause) {
      toast.error('Investigation failed', getErrorMessage(cause))
    } finally {
      setRunning(false)
    }
  }

  const requestApproval = async () => {
    if (!approvalTarget || !detail.data) return
    setRequesting(true)
    try {
      const approval = await approvalsApi.create({
        investigationId: detail.data.investigation.id,
        actionKey: approvalTarget.actionKey,
        justification: justification.trim() || undefined,
      })
      toast.success('Approval requested', `${approval.actionLabel} · ${approval.status}`)
      setApprovalTarget(null)
      setJustification('')
      detail.reload()
      list.reload()
    } catch (cause) {
      toast.error('Could not request approval', getErrorMessage(cause))
    } finally {
      setRequesting(false)
    }
  }

  const openTool = (tool: ToolDescriptor) => {
    setActiveTool(tool)
    setToolArgs({})
    setToolError(null)
    setToolResult(null)
  }

  const executeTool = async () => {
    if (!activeTool) return
    const required = activeTool.inputSchema.required ?? []
    const missing = required.filter((field) => !toolArgs[field]?.trim())
    if (missing.length > 0) {
      setToolError(`Missing required argument: ${missing.join(', ')}`)
      return
    }
    const args: Record<string, unknown> = {}
    for (const [field, schema] of Object.entries(activeTool.inputSchema.properties ?? {})) {
      const raw = toolArgs[field]
      if (raw === undefined || raw.trim() === '') continue
      args[field] = schema.type === 'integer' ? Number(raw) : raw.trim()
    }
    setToolError(null)
    setToolRunning(true)
    try {
      const result = await toolsApi.execute(activeTool.key, args)
      setToolResult(result)
      toast.success(`${activeTool.name} finished`, `${result.durationMs} ms · recorded in the audit trail`)
    } catch (cause) {
      setToolError(getErrorMessage(cause))
    } finally {
      setToolRunning(false)
    }
  }

  const investigation = detail.data

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="AI investigation workspace"
        title="Evidence, not guesses."
        description="The rule engine analyses the incident's service, stored logs, dependency edges and incident history. Every hypothesis cites the evidence that produced it."
        actions={
          <>
            <Button size="sm" variant="ghost" icon={RefreshCw} onClick={() => { list.reload(); detail.reload() }}>
              Refresh
            </Button>
            {canWrite && (
              <Button size="sm" variant="primary" icon={Plus} onClick={() => setRunOpen(true)}>
                New investigation
              </Button>
            )}
          </>
        }
      />

      {incidentFilter && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-line bg-ink-900/60 px-4 py-3 text-xs text-mist">
          <span>Filtered to investigations for incident #{incidentFilter}.</span>
          <button
            type="button"
            onClick={() => setSearchParams({})}
            className="text-paper underline decoration-ember/50 underline-offset-4"
          >
            Show all investigations
          </button>
        </div>
      )}

      <div className="grid gap-5 xl:grid-cols-[320px_minmax(0,1fr)]">
        <Card title="Investigation runs" padded={false} className="min-w-0 xl:self-start">
          {list.error ? (
            <div className="p-4">
              <ErrorState message={list.error} onRetry={list.reload} />
            </div>
          ) : list.loading && !list.data ? (
            <div className="p-4">
              <LoadingBlock rows={5} />
            </div>
          ) : !list.data || list.data.content.length === 0 ? (
            <EmptyState
              icon={Bot}
              title="No investigations yet"
              description="Run the rule engine against an incident to produce evidence-backed hypotheses."
              action={
                canWrite ? (
                  <Button size="sm" variant="primary" onClick={() => setRunOpen(true)}>
                    Run investigation
                  </Button>
                ) : undefined
              }
            />
          ) : (
            <>
              <ul className="max-h-[640px] divide-y divide-line/70 overflow-y-auto">
                {list.data.content.map((item) => {
                  const active = item.id === selectedId
                  return (
                    <li key={item.id}>
                      <button
                        type="button"
                        onClick={() => selectInvestigation(item.id)}
                        className={cx(
                          'w-full px-4 py-3.5 text-left transition-colors',
                          active ? 'bg-ink-700/60' : 'hover:bg-ink-800/50',
                        )}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <div className="min-w-0">
                            <p className="font-mono text-[10px] text-mist">{item.incidentReference}</p>
                            <p className="mt-0.5 truncate text-xs font-medium text-paper">{item.incidentTitle}</p>
                          </div>
                          <span className="font-mono text-[11px] text-ember-400">{item.confidence}%</span>
                        </div>
                        <div className="mt-2 flex items-center justify-between gap-2">
                          <InvestigationStatusBadge value={item.status} />
                          <span className="text-[10px] text-mist">{formatRelative(item.createdAt)}</span>
                        </div>
                      </button>
                    </li>
                  )
                })}
              </ul>
              {list.data.totalPages > 1 && (
                <div className="flex items-center justify-between border-t border-line px-4 py-2.5">
                  <Button size="sm" variant="ghost" disabled={page === 0} onClick={() => setPage((value) => value - 1)}>
                    Previous
                  </Button>
                  <span className="text-[10px] text-mist">
                    {page + 1} / {list.data.totalPages}
                  </span>
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={page + 1 >= list.data.totalPages}
                    onClick={() => setPage((value) => value + 1)}
                  >
                    Next
                  </Button>
                </div>
              )}
            </>
          )}
        </Card>

        <div className="min-w-0 space-y-5">
          {detail.loading && !detail.data ? (
            <Card>
              <LoadingBlock rows={7} />
            </Card>
          ) : detail.error ? (
            <ErrorState message={detail.error} onRetry={detail.reload} />
          ) : !investigation ? (
            <Card>
              <EmptyState
                icon={Sparkles}
                title="Select an investigation"
                description="Choose a run from the left, or start a new one against an incident."
              />
            </Card>
          ) : (
            <>
              <Card>
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-[11px] text-mist">
                        {investigation.investigation.incidentReference}
                      </span>
                      <InvestigationStatusBadge value={investigation.investigation.status} />
                      <Badge tone="neutral">{investigation.investigation.engine}</Badge>
                    </div>
                    <h2 className="mt-2 font-display text-2xl tracking-tight text-paper">
                      {investigation.investigation.incidentTitle}
                    </h2>
                    <p className="mt-1 text-[11px] text-mist">
                      Run {formatDateTime(investigation.investigation.startedAt)} ·{' '}
                      {formatMs(investigation.investigation.durationMs)} · initiated by{' '}
                      {investigation.investigation.initiatedBy}
                    </p>
                  </div>
                  <div className="w-full max-w-[220px]">
                    <ConfidenceBar value={investigation.investigation.confidence} />
                    <Link
                      to={`/incidents/${investigation.investigation.incidentId}`}
                      className="mt-3 inline-flex items-center gap-1 text-[11px] text-mist hover:text-paper"
                    >
                      Open incident <ExternalLink className="h-3 w-3" />
                    </Link>
                  </div>
                </div>
                <div className="mt-5 rounded-xl border border-line bg-ink-950/50 p-4">
                  <p className="text-xs leading-relaxed text-paper/85">{investigation.investigation.summary}</p>
                </div>
              </Card>

              <Card
                title="Hypotheses"
                description="Ordered by rule confidence. Evidence weights are shown per record."
                padded={false}
              >
                {investigation.hypotheses.length === 0 ? (
                  <EmptyState
                    icon={Gauge}
                    title="No rule matched"
                    description="The engine deliberately returns no hypothesis instead of inventing one. Collect more evidence and run again."
                  />
                ) : (
                  <div className="divide-y divide-line/70">
                    {investigation.hypotheses.map((hypothesis) => (
                      <article key={hypothesis.ruleKey} className="px-5 py-4">
                        <div className="flex flex-wrap items-start justify-between gap-3">
                          <div>
                            <div className="flex items-center gap-2">
                              <h3 className="text-sm font-medium text-paper">{hypothesis.title}</h3>
                              <span className="rounded-full border border-line bg-ink-800 px-2 py-0.5 font-mono text-[9px] text-mist">
                                {hypothesis.ruleKey}
                              </span>
                            </div>
                            <p className="mt-1.5 max-w-2xl text-[11px] leading-relaxed text-mist">
                              {hypothesis.explanation}
                            </p>
                          </div>
                          <Badge tone={hypothesis.confidence >= 75 ? 'accent' : 'warning'}>
                            {hypothesis.confidence}% rule score
                          </Badge>
                        </div>

                        <ul className="mt-3 space-y-2">
                          {hypothesis.evidence.map((evidence) => (
                            <li
                              key={evidence.id}
                              className="flex flex-wrap items-start gap-2 rounded-lg border border-line/70 bg-ink-950/40 px-3 py-2"
                            >
                              <Badge tone="neutral">{titleCase(evidence.type)}</Badge>
                              <span className="font-mono text-[10px] text-mist">{evidence.source}</span>
                              <p className="min-w-0 flex-1 text-[11px] leading-relaxed text-paper/80">
                                {evidence.description}
                              </p>
                              <span className="rounded bg-ink-800 px-1.5 py-0.5 font-mono text-[9px] text-mist">
                                w{evidence.weight}
                              </span>
                            </li>
                          ))}
                        </ul>
                      </article>
                    ))}
                  </div>
                )}
              </Card>

              <Card
                title="Recommended remediation"
                description="Only allowlisted actions can be requested. Execution requires an independent approval."
                padded={false}
              >
                {investigation.recommendations.length === 0 ? (
                  <EmptyState
                    icon={ShieldCheck}
                    title="No remediation recommended"
                    description="No evidence-backed action is available for this run."
                  />
                ) : (
                  <ul className="divide-y divide-line/70">
                    {investigation.recommendations.map((recommendation) => (
                      <li key={recommendation.actionKey} className="px-5 py-4">
                        <div className="flex flex-wrap items-start justify-between gap-3">
                          <div className="min-w-0">
                            <div className="flex flex-wrap items-center gap-2">
                              <h3 className="text-sm font-medium text-paper">{recommendation.actionLabel}</h3>
                              <RiskBadge value={recommendation.riskLevel} />
                              {recommendation.approvalStatus && (
                                <ApprovalStatusBadge value={recommendation.approvalStatus} />
                              )}
                            </div>
                            <p className="mt-1.5 max-w-2xl text-[11px] leading-relaxed text-mist">
                              {recommendation.rationale}
                            </p>
                            <p className="mt-1 font-mono text-[9px] uppercase tracking-wider text-mist/70">
                              {recommendation.actionKey}
                            </p>
                          </div>
                          <div className="shrink-0">
                            {recommendation.approvalId ? (
                              <Link
                                to={`/approvals?approvalId=${recommendation.approvalId}`}
                                className="inline-flex items-center gap-1 text-[11px] text-ember-400 hover:text-ember"
                              >
                                View approval <ChevronRight className="h-3 w-3" />
                              </Link>
                            ) : canWrite ? (
                              <Button
                                size="sm"
                                variant="secondary"
                                icon={ClipboardCheck}
                                onClick={() => {
                                  setApprovalTarget(recommendation)
                                  setJustification('')
                                }}
                              >
                                Request approval
                              </Button>
                            ) : (
                              <span className="text-[10px] text-mist">Read-only</span>
                            )}
                          </div>
                        </div>
                      </li>
                    ))}
                  </ul>
                )}
              </Card>

              {investigation.approvals.length > 0 && (
                <Card title="Linked approvals" padded={false}>
                  <ul className="divide-y divide-line/70">
                    {investigation.approvals.map((approval) => (
                      <li key={approval.id} className="flex flex-wrap items-center justify-between gap-2 px-5 py-3">
                        <div className="flex items-center gap-2">
                          <span className="text-xs text-paper">{approval.actionLabel}</span>
                          <RiskBadge value={approval.riskLevel} />
                        </div>
                        <div className="flex items-center gap-3">
                          <ApprovalStatusBadge value={approval.status} />
                          <span className="text-[10px] text-mist">{formatRelative(approval.requestedAt)}</span>
                        </div>
                      </li>
                    ))}
                  </ul>
                </Card>
              )}
            </>
          )}
        </div>
      </div>

      <Card
        title="Controlled agent tools"
        description="An allowlisted registry with typed inputs, role checks and audit logging. No shell access and no arbitrary code execution."
      >
        {tools.error ? (
          <ErrorState message={tools.error} onRetry={tools.reload} />
        ) : tools.loading && !tools.data ? (
          <LoadingBlock rows={4} />
        ) : (
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {(tools.data ?? []).map((tool) => (
              <div key={tool.key} className="rounded-xl border border-line bg-ink-950/40 p-4">
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <Wrench className="h-3.5 w-3.5 text-ember" />
                    <p className="text-xs font-medium text-paper">{tool.name}</p>
                  </div>
                  {tool.simulation && <Badge tone="neutral">Simulation</Badge>}
                </div>
                <p className="mt-2 text-[11px] leading-relaxed text-mist">{tool.description}</p>
                <p className="mt-2 font-mono text-[9px] uppercase tracking-wider text-mist/70">{tool.key}</p>
                <div className="mt-3 flex items-center justify-between gap-2">
                  <span className="text-[10px] text-mist">{tool.allowedRoles.join(' · ')}</span>
                  <Button
                    size="sm"
                    variant="secondary"
                    icon={Play}
                    disabled={!canWrite}
                    onClick={() => openTool(tool)}
                  >
                    Run
                  </Button>
                </div>
              </div>
            ))}
          </div>
        )}
        {!canWrite && (
          <p className="mt-4 text-[11px] text-mist">
            Tool execution is limited to engineers and administrators. The API rejects calls from other roles.
          </p>
        )}
      </Card>

      <Modal
        open={runOpen}
        onClose={() => setRunOpen(false)}
        title="Run a new investigation"
        description="The engine reads stored logs from the last 72 hours plus dependency and incident history."
        footer={
          <>
            <Button variant="ghost" onClick={() => setRunOpen(false)} disabled={running}>
              Cancel
            </Button>
            <Button
              variant="primary"
              icon={Bot}
              loading={running}
              disabled={!runIncidentId}
              onClick={runInvestigation}
            >
              Run investigation
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          <Field label="Incident" htmlFor="run-incident" required>
            <Select
              id="run-incident"
              value={runIncidentId}
              onChange={(event) => setRunIncidentId(event.target.value)}
            >
              <option value="">Select an incident</option>
              {(incidentOptions.data?.content ?? []).map((incident) => (
                <option key={incident.id} value={incident.id}>
                  {incident.reference} — {incident.title} ({titleCase(incident.status)})
                </option>
              ))}
            </Select>
          </Field>
          <p className="text-[11px] leading-relaxed text-mist">
            The engine is deterministic: identical evidence always produces identical findings. Investigations are
            persisted so the evidence can be audited later.
          </p>
        </div>
      </Modal>

      <Modal
        open={approvalTarget !== null}
        onClose={() => setApprovalTarget(null)}
        title="Request approval"
        description="A different engineer or administrator must review this request before anything executes."
        size="md"
        footer={
          <>
            <Button variant="ghost" onClick={() => setApprovalTarget(null)} disabled={requesting}>
              Cancel
            </Button>
            <Button variant="primary" loading={requesting} onClick={requestApproval}>
              Submit request
            </Button>
          </>
        }
      >
        {approvalTarget && (
          <div className="space-y-4">
            <div className="rounded-xl border border-line bg-ink-950/50 p-4">
              <div className="flex items-center gap-2">
                <p className="text-sm text-paper">{approvalTarget.actionLabel}</p>
                <RiskBadge value={approvalTarget.riskLevel} />
              </div>
              <p className="mt-2 text-[11px] leading-relaxed text-mist">{approvalTarget.rationale}</p>
            </div>
            <Field label="Justification" htmlFor="approval-justification" hint="Optional">
              <Textarea
                id="approval-justification"
                placeholder="Why should the reviewer approve this action?"
                value={justification}
                onChange={(event) => setJustification(event.target.value)}
              />
            </Field>
            <p className="text-[11px] leading-relaxed text-mist">
              Requester: {user?.fullName}. You will not be able to decide this request yourself.
            </p>
          </div>
        )}
      </Modal>

      <Modal
        open={activeTool !== null}
        onClose={() => setActiveTool(null)}
        title={activeTool ? activeTool.name : 'Tool'}
        description={activeTool?.description}
        size="lg"
        footer={
          <>
            <Button variant="ghost" onClick={() => setActiveTool(null)}>
              Close
            </Button>
            <Button
              variant="primary"
              icon={Terminal}
              loading={toolRunning}
              disabled={toolResult !== null}
              onClick={executeTool}
            >
              Execute tool
            </Button>
          </>
        }
      >
        {activeTool && (
          <div className="space-y-4">
            {toolError && (
              <div className="rounded-xl border border-red-500/25 bg-red-500/[0.07] px-4 py-3 text-xs text-red-200">
                {toolError}
              </div>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              {Object.entries(activeTool.inputSchema.properties ?? {}).map(([field, schema]) => (
                <Field
                  key={field}
                  label={field}
                  htmlFor={`tool-${field}`}
                  hint={schema.description}
                  required={(activeTool.inputSchema.required ?? []).includes(field)}
                >
                  <Input
                    id={`tool-${field}`}
                    type={schema.type === 'integer' ? 'number' : 'text'}
                    min={schema.minimum}
                    max={schema.maximum}
                    value={toolArgs[field] ?? ''}
                    onChange={(event) =>
                      setToolArgs((current) => ({ ...current, [field]: event.target.value }))
                    }
                  />
                </Field>
              ))}
            </div>
            {toolResult ? (
              <div>
                <div className="mb-2 flex items-center justify-between">
                  <p className="overline">Structured output</p>
                  <span className="font-mono text-[10px] text-mist">{toolResult.durationMs} ms</span>
                </div>
                <JsonBlock value={toolResult.output} />
              </div>
            ) : (
              <p className="text-[11px] leading-relaxed text-mist">
                The tool validates its input against the schema before running. Every call is audited with the actor,
                tool key and duration.
              </p>
            )}
          </div>
        )}
      </Modal>
    </div>
  )
}
