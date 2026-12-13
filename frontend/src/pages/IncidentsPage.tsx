import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { Plus, Search, Siren } from 'lucide-react'
import { incidentsApi, servicesApi, usersApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatRelative } from '../lib/format'
import { useAuth } from '../context/AuthContext'
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  LoadingBlock,
  PageHeader,
  Pagination,
  Select,
} from '../components/ui'
import { IncidentStatusBadge, SeverityBadge } from '../components/status'
import { IncidentFormModal } from '../components/IncidentFormModal'

export default function IncidentsPage() {
  const { hasRole } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const canWrite = hasRole('ADMIN', 'ENGINEER')

  const [searchInput, setSearchInput] = useState('')
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState('')
  const [severity, setSeverity] = useState(searchParams.get('severity') ?? '')
  const [serviceId, setServiceId] = useState(searchParams.get('serviceId') ?? '')
  const [page, setPage] = useState(0)
  const [createOpen, setCreateOpen] = useState(false)

  const services = useApi(() => servicesApi.list({ size: 100, sort: 'name,asc' }), 'service-options')
  const engineers = useApi(
    () => (canWrite ? usersApi.engineers() : Promise.resolve([])),
    `engineer-options-${canWrite}`,
  )
  const { data, loading, error, reload } = useApi(
    () =>
      incidentsApi.list({
        q: query || undefined,
        status: status || undefined,
        severity: severity || undefined,
        serviceId: serviceId || undefined,
        page,
        size: 20,
        sort: 'createdAt,desc',
      }),
    JSON.stringify([query, status, severity, serviceId, page]),
  )

  const applySearch = (event: FormEvent) => {
    event.preventDefault()
    setQuery(searchInput.trim())
    setPage(0)
  }

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Incident management"
        title="Incidents"
        description="Open, triage and progress incidents through the supported state machine. Every transition is validated server-side."
        actions={
          canWrite ? (
            <Button variant="primary" icon={Plus} onClick={() => setCreateOpen(true)}>
              Open incident
            </Button>
          ) : undefined
        }
      />

      <Card padded={false}>
        <div className="flex flex-wrap items-end gap-3 border-b border-line px-5 py-4">
          <form onSubmit={applySearch} className="flex flex-1 items-end gap-2">
            <Field label="Search" htmlFor="incident-search" className="min-w-[200px] flex-1">
              <div className="relative">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-mist" />
                <Input
                  id="incident-search"
                  className="pl-9"
                  placeholder="Reference, title or description"
                  value={searchInput}
                  onChange={(event) => setSearchInput(event.target.value)}
                />
              </div>
            </Field>
            <Button type="submit" variant="secondary">
              Search
            </Button>
          </form>

          <Field label="Status" htmlFor="incident-status-filter">
            <Select
              id="incident-status-filter"
              className="w-40"
              value={status}
              onChange={(event) => {
                setStatus(event.target.value)
                setPage(0)
              }}
            >
              <option value="">All statuses</option>
              <option value="OPEN">Open</option>
              <option value="INVESTIGATING">Investigating</option>
              <option value="MITIGATING">Mitigating</option>
              <option value="RESOLVED">Resolved</option>
            </Select>
          </Field>

          <Field label="Severity" htmlFor="incident-severity-filter">
            <Select
              id="incident-severity-filter"
              className="w-36"
              value={severity}
              onChange={(event) => {
                setSeverity(event.target.value)
                setPage(0)
              }}
            >
              <option value="">All severities</option>
              <option value="LOW">Low</option>
              <option value="MEDIUM">Medium</option>
              <option value="HIGH">High</option>
              <option value="CRITICAL">Critical</option>
            </Select>
          </Field>

          <Field label="Service" htmlFor="incident-service-filter">
            <Select
              id="incident-service-filter"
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
        </div>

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
            icon={Siren}
            title="No incidents match"
            description="Adjust the filters or open a new incident to start an investigation."
            action={
              canWrite ? (
                <Button size="sm" variant="primary" icon={Plus} onClick={() => setCreateOpen(true)}>
                  Open incident
                </Button>
              ) : undefined
            }
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Incident</th>
                    <th>Severity</th>
                    <th>Status</th>
                    <th>Service</th>
                    <th>Assignee</th>
                    <th>Created</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((incident) => (
                    <tr
                      key={incident.id}
                      className="cursor-pointer"
                      onClick={() => navigate(`/incidents/${incident.id}`)}
                    >
                      <td>
                        <Link
                          to={`/incidents/${incident.id}`}
                          onClick={(event) => event.stopPropagation()}
                          className="text-xs font-medium text-paper hover:text-ember-400"
                        >
                          {incident.title}
                        </Link>
                        <p className="mt-0.5 font-mono text-[10px] text-mist">{incident.reference}</p>
                      </td>
                      <td>
                        <SeverityBadge value={incident.severity} />
                      </td>
                      <td>
                        <IncidentStatusBadge value={incident.status} />
                      </td>
                      <td className="text-xs text-paper/80">{incident.serviceName}</td>
                      <td className="text-xs text-mist">{incident.assignedTo?.fullName ?? 'Unassigned'}</td>
                      <td className="text-xs text-mist">{formatRelative(incident.createdAt)}</td>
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

      <IncidentFormModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        services={services.data?.content ?? []}
        engineers={engineers.data ?? []}
        onCreated={(detail) => {
          setCreateOpen(false)
          navigate(`/incidents/${detail.incident.id}`)
        }}
      />
    </div>
  )
}
