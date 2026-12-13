import { useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import { ArrowDownWideNarrow, ArrowUpNarrowWide, FileSearch, Search, X } from 'lucide-react'
import { logsApi, servicesApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, toIsoOrUndefined } from '../lib/format'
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
import { LogSeverityBadge } from '../components/status'
import type { LogEntry } from '../lib/types'

export default function LogsPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const [searchInput, setSearchInput] = useState('')
  const [query, setQuery] = useState('')
  const [serviceId, setServiceId] = useState(searchParams.get('serviceId') ?? '')
  const [severity, setSeverity] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [sortDirection, setSortDirection] = useState<'desc' | 'asc'>('desc')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<LogEntry | null>(null)
  const incidentId = searchParams.get('incidentId') ?? ''

  const services = useApi(() => servicesApi.list({ size: 100, sort: 'name,asc' }), 'log-service-options')
  const { data, loading, error, reload } = useApi(
    () =>
      logsApi.search({
        q: query || undefined,
        serviceId: serviceId || undefined,
        incidentId: incidentId || undefined,
        severity: severity || undefined,
        from: toIsoOrUndefined(from),
        to: toIsoOrUndefined(to),
        page,
        size: 25,
        sort: `occurredAt,${sortDirection}`,
      }),
    JSON.stringify([query, serviceId, incidentId, severity, from, to, sortDirection, page]),
  )

  const applySearch = (event: FormEvent) => {
    event.preventDefault()
    setQuery(searchInput.trim())
    setPage(0)
  }

  const clearFilters = () => {
    setSearchInput('')
    setQuery('')
    setServiceId('')
    setSeverity('')
    setFrom('')
    setTo('')
    setPage(0)
    if (incidentId) {
      setSearchParams({})
    }
  }

  const activeFilters = [query, serviceId, severity, from, to, incidentId].filter(Boolean).length

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Log explorer"
        title="Application logs"
        description="Search stored application logs by keyword, service, severity, incident and time range. All entries are simulated."
      />

      <Card padded={false}>
        <div className="space-y-3 border-b border-line px-5 py-4">
          <div className="flex flex-wrap items-end gap-3">
            <form onSubmit={applySearch} className="flex flex-1 items-end gap-2">
              <Field label="Keyword" htmlFor="log-search" className="min-w-[200px] flex-1">
                <div className="relative">
                  <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-mist" />
                  <Input
                    id="log-search"
                    className="pl-9"
                    placeholder="Message, request id, event type or error code"
                    value={searchInput}
                    onChange={(event) => setSearchInput(event.target.value)}
                  />
                </div>
              </Field>
              <Button type="submit" variant="secondary">
                Search
              </Button>
            </form>

            <Field label="Service" htmlFor="log-service">
              <Select
                id="log-service"
                className="w-48"
                value={serviceId}
                onChange={(event) => {
                  setServiceId(event.target.value)
                  setPage(0)
                }}
              >
                <option value="">All services</option>
                {(services.data?.content ?? []).map((service) => (
                  <option key={service.id} value={service.id}>
                    {service.name}
                  </option>
                ))}
              </Select>
            </Field>

            <Field label="Severity" htmlFor="log-severity">
              <Select
                id="log-severity"
                className="w-32"
                value={severity}
                onChange={(event) => {
                  setSeverity(event.target.value)
                  setPage(0)
                }}
              >
                <option value="">Any</option>
                <option value="DEBUG">Debug</option>
                <option value="INFO">Info</option>
                <option value="WARN">Warn</option>
                <option value="ERROR">Error</option>
                <option value="FATAL">Fatal</option>
              </Select>
            </Field>
          </div>

          <div className="flex flex-wrap items-end gap-3">
            <Field label="From" htmlFor="log-from">
              <Input
                id="log-from"
                type="datetime-local"
                className="w-52"
                value={from}
                onChange={(event) => {
                  setFrom(event.target.value)
                  setPage(0)
                }}
              />
            </Field>
            <Field label="To" htmlFor="log-to">
              <Input
                id="log-to"
                type="datetime-local"
                className="w-52"
                value={to}
                onChange={(event) => {
                  setTo(event.target.value)
                  setPage(0)
                }}
              />
            </Field>

            <div className="flex flex-1 items-center justify-end gap-2">
              {incidentId && (
                <button
                  type="button"
                  onClick={() => {
                    setSearchParams({})
                    setPage(0)
                  }}
                  className="inline-flex items-center gap-1.5 rounded-full border border-ember/30 bg-ember/10 px-3 py-1 text-[11px] text-ember-400"
                >
                  Incident filter #{incidentId}
                  <X className="h-3 w-3" />
                </button>
              )}
              {activeFilters > 0 && (
                <Button size="sm" variant="ghost" onClick={clearFilters}>
                  Clear filters
                </Button>
              )}
              <Button
                size="sm"
                variant="secondary"
                icon={sortDirection === 'desc' ? ArrowDownWideNarrow : ArrowUpNarrowWide}
                onClick={() => {
                  setSortDirection((current) => (current === 'desc' ? 'asc' : 'desc'))
                  setPage(0)
                }}
              >
                {sortDirection === 'desc' ? 'Newest first' : 'Oldest first'}
              </Button>
            </div>
          </div>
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
            icon={FileSearch}
            title="No log events match"
            description="Broaden the time range, remove the keyword or choose another service."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th className="w-44">Timestamp</th>
                    <th className="w-24">Severity</th>
                    <th className="w-44">Service</th>
                    <th>Message</th>
                    <th className="w-20">HTTP</th>
                    <th className="w-24">Latency</th>
                    <th className="w-36">Request</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((log) => (
                    <tr key={log.id} className="cursor-pointer" onClick={() => setSelected(log)}>
                      <td className="whitespace-nowrap font-mono text-[11px] text-mist">
                        {formatDateTime(log.occurredAt)}
                      </td>
                      <td>
                        <LogSeverityBadge value={log.severity} />
                      </td>
                      <td className="text-xs text-paper/80">{log.serviceName}</td>
                      <td>
                        <p className="max-w-xl truncate font-mono text-[11px] text-paper/85">{log.message}</p>
                        <p className="mt-0.5 text-[10px] uppercase tracking-wide text-mist">
                          {log.eventType ?? 'unclassified'}
                          {log.incidentReference ? ` · ${log.incidentReference}` : ''}
                        </p>
                      </td>
                      <td className="font-mono text-[11px]">{log.httpStatus ?? '—'}</td>
                      <td className="font-mono text-[11px]">{log.latencyMs ? `${log.latencyMs} ms` : '—'}</td>
                      <td className="font-mono text-[10px] text-mist">{log.requestId ?? '—'}</td>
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
        title="Log event"
        description={selected ? `${selected.serviceName} · ${formatDateTime(selected.occurredAt)}` : undefined}
        size="lg"
      >
        {selected && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-2">
              <LogSeverityBadge value={selected.severity} />
              {selected.eventType && (
                <span className="rounded-full border border-line bg-ink-800 px-2.5 py-0.5 font-mono text-[10px] text-mist">
                  {selected.eventType}
                </span>
              )}
              {selected.httpStatus && (
                <span className="rounded-full border border-line bg-ink-800 px-2.5 py-0.5 font-mono text-[10px] text-mist">
                  HTTP {selected.httpStatus}
                </span>
              )}
              {selected.latencyMs !== null && selected.latencyMs !== undefined && (
                <span className="rounded-full border border-line bg-ink-800 px-2.5 py-0.5 font-mono text-[10px] text-mist">
                  {selected.latencyMs} ms
                </span>
              )}
            </div>

            <div className="rounded-xl border border-line bg-ink-950/70 p-4">
              <p className="font-mono text-xs leading-relaxed text-paper/90">{selected.message}</p>
            </div>

            <JsonBlock
              value={{
                service: selected.serviceName,
                occurredAt: selected.occurredAt,
                severity: selected.severity,
                logger: selected.logger,
                requestId: selected.requestId,
                incident: selected.incidentReference,
                errorCode: selected.errorCode,
              }}
            />
          </div>
        )}
      </Modal>
    </div>
  )
}
