import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Plus, Search, Server } from 'lucide-react'
import { servicesApi } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatRelative, titleCase } from '../lib/format'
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
import { EnvironmentBadge, HealthBadge } from '../components/status'
import { ServiceFormModal } from '../components/ServiceFormModal'

export default function ServicesPage() {
  const { hasRole } = useAuth()
  const navigate = useNavigate()
  const [searchInput, setSearchInput] = useState('')
  const [query, setQuery] = useState('')
  const [environment, setEnvironment] = useState('')
  const [health, setHealth] = useState('')
  const [page, setPage] = useState(0)
  const [createOpen, setCreateOpen] = useState(false)

  const { data, loading, error, reload } = useApi(
    () =>
      servicesApi.list({
        q: query || undefined,
        environment: environment || undefined,
        healthStatus: health || undefined,
        page,
        size: 15,
        sort: 'name,asc',
      }),
    JSON.stringify([query, environment, health, page]),
  )

  const applySearch = (event: FormEvent) => {
    event.preventDefault()
    setQuery(searchInput.trim())
    setPage(0)
  }

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Service catalog"
        title="Monitored services"
        description="Every service is simulated. Health is recomputed from stored log signals by the health check action."
        actions={
          hasRole('ADMIN') ? (
            <Button variant="primary" icon={Plus} onClick={() => setCreateOpen(true)}>
              Register service
            </Button>
          ) : undefined
        }
      />

      <Card padded={false}>
        <div className="flex flex-wrap items-end gap-3 border-b border-line px-5 py-4">
          <form onSubmit={applySearch} className="flex flex-1 items-end gap-2">
            <Field label="Search" htmlFor="service-search" className="min-w-[200px] flex-1">
              <div className="relative">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-mist" />
                <Input
                  id="service-search"
                  className="pl-9"
                  placeholder="Name, description or team"
                  value={searchInput}
                  onChange={(event) => setSearchInput(event.target.value)}
                />
              </div>
            </Field>
            <Button type="submit" variant="secondary">
              Search
            </Button>
          </form>

          <Field label="Environment" htmlFor="service-environment-filter">
            <Select
              id="service-environment-filter"
              className="w-40"
              value={environment}
              onChange={(event) => {
                setEnvironment(event.target.value)
                setPage(0)
              }}
            >
              <option value="">All environments</option>
              <option value="PRODUCTION">Production</option>
              <option value="STAGING">Staging</option>
              <option value="DEVELOPMENT">Development</option>
            </Select>
          </Field>

          <Field label="Health" htmlFor="service-health-filter">
            <Select
              id="service-health-filter"
              className="w-36"
              value={health}
              onChange={(event) => {
                setHealth(event.target.value)
                setPage(0)
              }}
            >
              <option value="">All health</option>
              <option value="HEALTHY">Healthy</option>
              <option value="DEGRADED">Degraded</option>
              <option value="DOWN">Down</option>
              <option value="MAINTENANCE">Maintenance</option>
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
            icon={Server}
            title="No services match"
            description="Adjust the filters, or register the first service in the catalog."
            action={
              hasRole('ADMIN') ? (
                <Button variant="primary" size="sm" icon={Plus} onClick={() => setCreateOpen(true)}>
                  Register service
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
                    <th>Service</th>
                    <th>Environment</th>
                    <th>Health</th>
                    <th>Active incidents</th>
                    <th>Last check</th>
                    <th>Updated</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((service) => (
                    <tr
                      key={service.id}
                      className="cursor-pointer"
                      onClick={() => navigate(`/services/${service.id}`)}
                    >
                      <td>
                        <Link
                          to={`/services/${service.id}`}
                          onClick={(event) => event.stopPropagation()}
                          className="font-medium text-paper hover:text-ember-400"
                        >
                          {service.name}
                        </Link>
                        <p className="mt-0.5 text-[11px] text-mist">{service.owningTeam}</p>
                      </td>
                      <td>
                        <EnvironmentBadge value={service.environment} />
                      </td>
                      <td>
                        <HealthBadge value={service.healthStatus} />
                      </td>
                      <td className="font-mono text-xs">{service.activeIncidents}</td>
                      <td className="text-xs text-mist">
                        {service.lastHealthCheckAt ? formatRelative(service.lastHealthCheckAt) : 'Never'}
                      </td>
                      <td className="text-xs text-mist">{formatRelative(service.updatedAt)}</td>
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

      <p className="text-[11px] text-mist">
        Health states: {['HEALTHY', 'DEGRADED', 'DOWN', 'MAINTENANCE'].map(titleCase).join(' · ')}. Simulated service
        health never contacts real infrastructure.
      </p>

      <ServiceFormModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onSaved={() => {
          setCreateOpen(false)
          reload()
        }}
      />
    </div>
  )
}
