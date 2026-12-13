import { useState, type FormEvent } from 'react'
import { RefreshCw, ScrollText, Search } from 'lucide-react'
import { auditApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, titleCase } from '../lib/format'
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  JsonBlock,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
  Select,
} from '../components/ui'
import { OutcomeBadge } from '../components/status'
import type { AuditEntry } from '../lib/types'

export default function AuditPage() {
  const [searchInput, setSearchInput] = useState('')
  const [action, setAction] = useState('')
  const [actorEmail, setActorEmail] = useState('')
  const [entityType, setEntityType] = useState('')
  const [outcome, setOutcome] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<AuditEntry | null>(null)

  const { data, loading, error, reload } = useApi(
    () =>
      auditApi.list({
        action: action || undefined,
        actorEmail: actorEmail || undefined,
        entityType: entityType || undefined,
        outcome: outcome || undefined,
        page,
        size: 25,
        sort: 'createdAt,desc',
      }),
    JSON.stringify([action, actorEmail, entityType, outcome, page]),
  )

  const applySearch = (event: FormEvent) => {
    event.preventDefault()
    setActorEmail(searchInput.trim())
    setPage(0)
  }

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Governance"
        title="Audit trail"
        description="Append-only records for authentication, changes, investigations, tool calls, approvals and executions. Administrators only."
        actions={
          <Button size="sm" variant="ghost" icon={RefreshCw} onClick={reload}>
            Refresh
          </Button>
        }
      />

      <Card padded={false}>
        <div className="flex flex-wrap items-end gap-3 border-b border-line px-5 py-4">
          <form onSubmit={applySearch} className="flex flex-1 items-end gap-2">
            <Field label="Actor email" htmlFor="audit-actor" className="min-w-[190px] flex-1">
              <div className="relative">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-mist" />
                <Input
                  id="audit-actor"
                  className="pl-9"
                  placeholder="admin@opspilot.dev"
                  value={searchInput}
                  onChange={(event) => setSearchInput(event.target.value)}
                />
              </div>
            </Field>
            <Button type="submit" variant="secondary">
              Search
            </Button>
          </form>

          <Field label="Action" htmlFor="audit-action">
            <Input
              id="audit-action"
              className="w-40"
              placeholder="APPROVAL_"
              value={action}
              onChange={(event) => {
                setAction(event.target.value)
                setPage(0)
              }}
            />
          </Field>

          <Field label="Entity" htmlFor="audit-entity">
            <Select
              id="audit-entity"
              className="w-36"
              value={entityType}
              onChange={(event) => {
                setEntityType(event.target.value)
                setPage(0)
              }}
            >
              <option value="">Any entity</option>
              <option value="AUTH">Auth</option>
              <option value="USER">User</option>
              <option value="SERVICE">Service</option>
              <option value="INCIDENT">Incident</option>
              <option value="INVESTIGATION">Investigation</option>
              <option value="APPROVAL">Approval</option>
              <option value="EXECUTION">Execution</option>
              <option value="TOOL">Tool</option>
            </Select>
          </Field>

          <Field label="Outcome" htmlFor="audit-outcome">
            <Select
              id="audit-outcome"
              className="w-32"
              value={outcome}
              onChange={(event) => {
                setOutcome(event.target.value)
                setPage(0)
              }}
            >
              <option value="">Any</option>
              <option value="SUCCESS">Success</option>
              <option value="FAILURE">Failure</option>
              <option value="DENIED">Denied</option>
            </Select>
          </Field>
        </div>

        {error ? (
          <div className="p-5">
            <ErrorState message={error} onRetry={reload} />
          </div>
        ) : loading && !data ? (
          <div className="p-5">
            <LoadingBlock rows={8} />
          </div>
        ) : !data || data.content.length === 0 ? (
          <EmptyState
            icon={ScrollText}
            title="No audit records match"
            description="Adjust the filters or clear the actor email."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th className="w-44">Timestamp</th>
                    <th>Actor</th>
                    <th>Action</th>
                    <th>Entity</th>
                    <th>Outcome</th>
                    <th>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((entry) => (
                    <tr key={entry.id} className="cursor-pointer" onClick={() => setSelected(entry)}>
                      <td className="whitespace-nowrap font-mono text-[11px] text-mist">
                        {formatDateTime(entry.createdAt)}
                      </td>
                      <td className="text-xs text-paper/80">{entry.actorEmail}</td>
                      <td className="text-xs text-paper">{titleCase(entry.action)}</td>
                      <td className="font-mono text-[10px] text-mist">
                        {entry.entityType}
                        {entry.entityId ? ` #${entry.entityId}` : ''}
                      </td>
                      <td>
                        <OutcomeBadge value={entry.outcome} />
                      </td>
                      <td>
                        <p className="max-w-md truncate text-[11px] text-mist">{entry.details ?? '—'}</p>
                      </td>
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
        title="Audit record"
        description={selected ? `${selected.action} · ${formatDateTime(selected.createdAt)}` : undefined}
        size="md"
      >
        {selected && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-2">
              <OutcomeBadge value={selected.outcome} />
              <span className="font-mono text-[10px] text-mist">{selected.entityType}</span>
            </div>
            {selected.details && (
              <div className="rounded-xl border border-line bg-ink-950/50 p-4">
                <p className="text-xs leading-relaxed text-paper/85">{selected.details}</p>
              </div>
            )}
            <JsonBlock
              value={{
                actor: selected.actorEmail,
                actorId: selected.actorId,
                action: selected.action,
                entityType: selected.entityType,
                entityId: selected.entityId,
                outcome: selected.outcome,
                ipAddress: selected.ipAddress,
                createdAt: selected.createdAt,
              }}
            />
            <p className="text-[10px] leading-relaxed text-mist">
              Audit records are written in an independent transaction so denied and failed actions are retained even
              when the business transaction rolls back.
            </p>
          </div>
        )}
      </Modal>
    </div>
  )
}
