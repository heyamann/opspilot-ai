import { useState } from 'react'
import { Activity, RefreshCw } from 'lucide-react'
import { executionsApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, formatMs } from '../lib/format'
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
} from '../components/ui'
import { ExecutionStatusBadge } from '../components/status'
import type { ExecutionSummary } from '../lib/types'

export default function ExecutionsPage() {
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<ExecutionSummary | null>(null)
  const { data, loading, error, reload } = useApi(
    () => executionsApi.list({ page, size: 20, sort: 'startedAt,desc' }),
    `executions-${page}`,
  )

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Execution history"
        title="Controlled executions"
        description="Every approved action produces at most one simulated execution. No production infrastructure is ever modified."
        actions={
          <Button size="sm" variant="ghost" icon={RefreshCw} onClick={reload}>
            Refresh
          </Button>
        }
      />

      <Card padded={false}>
        {error ? (
          <div className="p-5">
            <ErrorState message={error} onRetry={reload} />
          </div>
        ) : loading && !data ? (
          <div className="p-5">
            <LoadingBlock rows={6} />
          </div>
        ) : !data || data.content.length === 0 ? (
          <EmptyState
            icon={Activity}
            title="No executions recorded"
            description="Approve a pending action in the approval center to create the first simulated execution."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Action</th>
                    <th>Incident</th>
                    <th>Status</th>
                    <th>Executed by</th>
                    <th>Started</th>
                    <th>Duration</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((execution) => (
                    <tr key={execution.id} className="cursor-pointer" onClick={() => setSelected(execution)}>
                      <td>
                        <p className="text-xs text-paper">{execution.actionLabel}</p>
                        <p className="mt-0.5 font-mono text-[9px] uppercase tracking-wide text-mist">
                          {execution.actionKey}
                        </p>
                      </td>
                      <td className="font-mono text-[11px]">{execution.incidentReference}</td>
                      <td>
                        <ExecutionStatusBadge value={execution.status} />
                      </td>
                      <td className="text-xs text-paper/80">{execution.executedBy}</td>
                      <td className="text-xs text-mist">{formatDateTime(execution.startedAt)}</td>
                      <td className="font-mono text-[11px]">{formatMs(execution.durationMs)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination
              page={data.page}
              totalPages={data.totalPages}
              totalElements={data.totalElements}
              onPageChange={setPage}
            />
          </>
        )}
      </Card>

      <Modal
        open={selected !== null}
        onClose={() => setSelected(null)}
        title="Execution record"
        description={selected ? `${selected.actionLabel} · ${selected.incidentReference}` : undefined}
        size="md"
      >
        {selected && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-2">
              <ExecutionStatusBadge value={selected.status} />
              <span className="font-mono text-[10px] text-mist">{selected.actionKey}</span>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <p className="overline">Executed by</p>
                <p className="mt-1 text-sm text-paper">{selected.executedBy}</p>
              </div>
              <div>
                <p className="overline">Duration</p>
                <p className="mt-1 text-sm text-paper">{formatMs(selected.durationMs)}</p>
              </div>
              <div>
                <p className="overline">Started</p>
                <p className="mt-1 text-sm text-paper">{formatDateTime(selected.startedAt)}</p>
              </div>
              <div>
                <p className="overline">Completed</p>
                <p className="mt-1 text-sm text-paper">{formatDateTime(selected.completedAt)}</p>
              </div>
            </div>
            <div className="rounded-xl border border-line bg-ink-950/50 p-4">
              <p className="overline mb-1.5">Outcome</p>
              <p className="text-xs leading-relaxed text-paper/85">{selected.outcome}</p>
            </div>
            <p className="text-[10px] text-mist">
              Execution {selected.id} is linked to approval {selected.approvalId}. Duplicate execution is prevented by a
              database uniqueness constraint.
            </p>
          </div>
        )}
      </Modal>
    </div>
  )
}
