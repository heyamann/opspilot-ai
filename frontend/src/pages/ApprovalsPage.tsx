import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { ClipboardCheck, RefreshCw, ShieldAlert } from 'lucide-react'
import { approvalsApi, getErrorMessage } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, formatRelative } from '../lib/format'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import {
  Badge,
  Button,
  Card,
  ConfidenceBar,
  EmptyState,
  ErrorState,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
  Tabs,
  Textarea,
} from '../components/ui'
import {
  ApprovalStatusBadge,
  ExecutionStatusBadge,
  RiskBadge,
} from '../components/status'

const tabs = [
  { value: 'PENDING', label: 'Pending' },
  { value: 'ALL', label: 'All requests' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'EXPIRED', label: 'Expired' },
]

export default function ApprovalsPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const { user, hasRole } = useAuth()
  const toast = useToast()
  const canDecide = hasRole('ADMIN', 'ENGINEER')

  const initialApprovalId = Number(searchParams.get('approvalId'))
  const [activeApprovalId, setActiveApprovalId] = useState<number | null>(
    Number.isFinite(initialApprovalId) && initialApprovalId > 0 ? initialApprovalId : null,
  )
  const [tab, setTab] = useState('PENDING')
  const [page, setPage] = useState(0)
  const [note, setNote] = useState('')
  const [decisionError, setDecisionError] = useState<string | null>(null)
  const [deciding, setDeciding] = useState<'approve' | 'reject' | null>(null)

  const list = useApi(
    () =>
      approvalsApi.list({
        status: tab === 'ALL' ? undefined : tab,
        page,
        size: 20,
        sort: 'requestedAt,desc',
      }),
    JSON.stringify([tab, page]),
  )

  const detail = useApi(
    () => (activeApprovalId ? approvalsApi.get(activeApprovalId) : Promise.resolve(null)),
    `approval-${activeApprovalId ?? 'none'}`,
  )

  const openApproval = (id: number) => {
    setActiveApprovalId(id)
    setNote('')
    setDecisionError(null)
    const next = new URLSearchParams(searchParams)
    next.set('approvalId', String(id))
    setSearchParams(next, { replace: true })
  }

  const closeApproval = () => {
    setActiveApprovalId(null)
    setNote('')
    setDecisionError(null)
    const next = new URLSearchParams(searchParams)
    next.delete('approvalId')
    setSearchParams(next, { replace: true })
  }

  const decide = async (action: 'approve' | 'reject') => {
    if (!detail.data) return
    if (action === 'reject' && note.trim().length < 5) {
      setDecisionError('A rejection reason of at least 5 characters is required.')
      return
    }
    setDecisionError(null)
    setDeciding(action)
    try {
      const updated =
        action === 'approve'
          ? await approvalsApi.approve(detail.data.approval.id, note.trim() || undefined)
          : await approvalsApi.reject(detail.data.approval.id, note.trim())
      detail.setData(updated)
      setNote('')
      list.reload()
      toast.success(
        action === 'approve' ? 'Approval recorded and action executed' : 'Approval rejected',
        action === 'approve'
          ? 'A simulated execution record was created and audited.'
          : 'No execution was created for this request.',
      )
    } catch (cause) {
      setDecisionError(getErrorMessage(cause))
    } finally {
      setDeciding(null)
    }
  }

  const approval = detail.data?.approval
  const selfRequested = Boolean(approval && user && approval.requestedById === user.id)
  const adminOnlyRisk = Boolean(approval && approval.riskLevel === 'HIGH' && user?.role !== 'ADMIN')

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Approval center"
        title="Human decisions, recorded."
        description="Remediation only executes after an independent reviewer approves it. Requester, reviewer and timestamps are persisted in the audit trail."
        actions={
          <Button size="sm" variant="ghost" icon={RefreshCw} onClick={() => { list.reload(); detail.reload() }}>
            Refresh
          </Button>
        }
      />

      <div className="flex flex-wrap items-center justify-between gap-3">
        <Tabs
          value={tab}
          onChange={(value) => {
            setTab(value)
            setPage(0)
          }}
          options={tabs}
        />
        <p className="text-[11px] text-mist">
          High risk actions require administrator approval. Requesters cannot decide their own request.
        </p>
      </div>

      <Card padded={false}>
        {list.error ? (
          <div className="p-5">
            <ErrorState message={list.error} onRetry={list.reload} />
          </div>
        ) : list.loading && !list.data ? (
          <div className="p-5">
            <LoadingBlock rows={6} />
          </div>
        ) : !list.data || list.data.content.length === 0 ? (
          <EmptyState
            icon={ClipboardCheck}
            title="No approval requests"
            description="Requests created from an investigation recommendation appear here."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Incident</th>
                    <th>Action</th>
                    <th>Risk</th>
                    <th>Status</th>
                    <th>Requested by</th>
                    <th>Requested</th>
                    <th>Expires</th>
                    <th>Execution</th>
                  </tr>
                </thead>
                <tbody>
                  {list.data.content.map((approvalRow) => (
                    <tr key={approvalRow.id} className="cursor-pointer" onClick={() => openApproval(approvalRow.id)}>
                      <td className="font-mono text-[11px]">{approvalRow.incidentReference}</td>
                      <td>
                        <p className="text-xs text-paper">{approvalRow.actionLabel}</p>
                        <p className="mt-0.5 font-mono text-[9px] uppercase tracking-wide text-mist">
                          {approvalRow.actionKey}
                        </p>
                      </td>
                      <td>
                        <RiskBadge value={approvalRow.riskLevel} />
                      </td>
                      <td>
                        <ApprovalStatusBadge value={approvalRow.status} />
                      </td>
                      <td className="text-xs text-paper/80">{approvalRow.requestedBy}</td>
                      <td className="text-xs text-mist">{formatRelative(approvalRow.requestedAt)}</td>
                      <td className="text-xs text-mist">{formatRelative(approvalRow.expiresAt)}</td>
                      <td>
                        {approvalRow.executionStatus ? (
                          <ExecutionStatusBadge value={approvalRow.executionStatus} />
                        ) : (
                          <span className="text-[11px] text-mist">—</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination
              page={list.data.page}
              totalPages={list.data.totalPages}
              totalElements={list.data.totalElements}
              onPageChange={setPage}
            />
          </>
        )}
      </Card>

      <Modal
        open={activeApprovalId !== null}
        onClose={closeApproval}
        title="Approval request"
        description={approval ? `${approval.actionLabel} · ${approval.incidentReference}` : undefined}
        size="lg"
        footer={
          <Button variant="ghost" onClick={closeApproval}>
            Close
          </Button>
        }
      >
        {detail.loading && !detail.data ? (
          <LoadingBlock rows={6} />
        ) : detail.error ? (
          <ErrorState message={detail.error} onRetry={detail.reload} />
        ) : !detail.data ? null : (
          <div className="space-y-5">
            <div className="flex flex-wrap items-center gap-2">
              <ApprovalStatusBadge value={detail.data.approval.status} />
              <RiskBadge value={detail.data.approval.riskLevel} />
              {detail.data.approval.executionStatus && (
                <ExecutionStatusBadge value={detail.data.approval.executionStatus} />
              )}
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <p className="overline">Requested by</p>
                <p className="mt-1 text-sm text-paper">{detail.data.approval.requestedBy}</p>
                <p className="mt-0.5 text-[11px] text-mist">{formatDateTime(detail.data.approval.requestedAt)}</p>
              </div>
              <div>
                <p className="overline">Expires</p>
                <p className="mt-1 text-sm text-paper">{formatDateTime(detail.data.approval.expiresAt)}</p>
                <p className="mt-0.5 text-[11px] text-mist">{formatRelative(detail.data.approval.expiresAt)}</p>
              </div>
              <div>
                <p className="overline">Reviewer</p>
                <p className="mt-1 text-sm text-paper">{detail.data.approval.reviewedBy ?? 'Awaiting review'}</p>
                {detail.data.approval.decidedAt && (
                  <p className="mt-0.5 text-[11px] text-mist">{formatDateTime(detail.data.approval.decidedAt)}</p>
                )}
              </div>
              <div>
                <p className="overline">Incident</p>
                <Link
                  to={`/incidents/${detail.data.approval.incidentId}`}
                  className="mt-1 inline-block text-sm text-paper hover:text-ember-400"
                >
                  {detail.data.approval.incidentReference}
                </Link>
                <Link
                  to={`/investigations?id=${detail.data.approval.investigationId}`}
                  className="mt-0.5 block text-[11px] text-mist hover:text-paper"
                >
                  View supporting investigation →
                </Link>
              </div>
            </div>

            <div className="space-y-2">
              <ConfidenceBar
                value={detail.data.investigationConfidence}
                label="Investigation confidence"
              />
              <p className="text-[10px] text-mist">
                Confidence is rule-derived evidence strength, not a probability of success.
              </p>
            </div>

            {detail.data.approval.decisionReason && (
              <div className="rounded-xl border border-line bg-ink-950/40 px-4 py-3">
                <p className="overline mb-1">Decision note</p>
                <p className="text-xs leading-relaxed text-paper/85">{detail.data.approval.decisionReason}</p>
              </div>
            )}

            <div>
              <p className="overline mb-2">Action parameters</p>
              <pre className="overflow-x-auto rounded-xl border border-line bg-ink-950/70 p-4 font-mono text-[11px] leading-relaxed text-emerald-200/90">
                {JSON.stringify(detail.data.parameters, null, 2)}
              </pre>
            </div>

            <div>
              <p className="overline mb-2">Executions</p>
              {detail.data.executions.length === 0 ? (
                <p className="text-xs text-mist">No execution record. Approved requests execute exactly once.</p>
              ) : (
                <ul className="space-y-2">
                  {detail.data.executions.map((execution) => (
                    <li key={execution.id} className="rounded-xl border border-line bg-ink-950/40 p-3">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex items-center gap-2">
                          <ExecutionStatusBadge value={execution.status} />
                          <span className="text-[11px] text-mist">by {execution.executedBy}</span>
                        </div>
                        <span className="font-mono text-[10px] text-mist">
                          {execution.durationMs ?? 0} ms · {formatDateTime(execution.startedAt)}
                        </span>
                      </div>
                      <p className="mt-2 text-[11px] leading-relaxed text-paper/80">{execution.outcome}</p>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            {detail.data.approval.status === 'PENDING' && (
              <div className=" space-y-3 border-t border-line pt-4">
                {!canDecide && (
                  <p className="text-[11px] text-mist">Your role can view approvals but cannot decide them.</p>
                )}
                {selfRequested && (
                  <div className="flex items-start gap-2 rounded-xl border border-amber-400/25 bg-amber-400/[0.06] p-3 text-[11px] leading-relaxed text-amber-200">
                    <ShieldAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                    You requested this action. A different engineer or administrator must decide it.
                  </div>
                )}
                {adminOnlyRisk && (
                  <div className="flex items-start gap-2 rounded-xl border border-red-500/25 bg-red-500/[0.06] p-3 text-[11px] leading-relaxed text-red-200">
                    <ShieldAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                    High risk actions require administrator approval.
                  </div>
                )}

                {canDecide && !selfRequested && !adminOnlyRisk && (
                  <>
                    <Textarea
                      id="decision-note"
                      placeholder="Decision note. A rejection reason is mandatory (5+ characters)."
                      value={note}
                      onChange={(event) => setNote(event.target.value)}
                    />
                    {decisionError && <p className="text-[11px] text-red-300">{decisionError}</p>}
                    <div className="flex flex-wrap gap-2">
                      <Button
                        variant="primary"
                        loading={deciding === 'approve'}
                        onClick={() => decide('approve')}
                        disabled={deciding !== null}
                      >
                        Approve and execute
                      </Button>
                      <Button
                        variant="danger"
                        loading={deciding === 'reject'}
                        onClick={() => decide('reject')}
                        disabled={deciding !== null}
                      >
                        Reject request
                      </Button>
                    </div>
                    <p className="text-[10px] leading-relaxed text-mist">
                      Approval triggers exactly one controlled simulated execution. Rejected or expired requests can
                      never execute.
                    </p>
                  </>
                )}
              </div>
            )}

            {detail.data.approval.status !== 'PENDING' && (
              <Badge tone="neutral">
                This request is {detail.data.approval.status.toLowerCase()} and can no longer be decided.
              </Badge>
            )}
          </div>
        )}
      </Modal>
    </div>
  )
}
