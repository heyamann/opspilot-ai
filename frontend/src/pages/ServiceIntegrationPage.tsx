import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ArrowLeft, Copy, KeyRound, Plus } from 'lucide-react'
import { servicesApi, getErrorMessage } from '../lib/api'
import { useApi } from '../lib/useApi'
import { formatDateTime, formatRelative } from '../lib/format'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  LoadingBlock,
  PageHeader,
} from '../components/ui'
import { EnvironmentBadge, HealthBadge } from '../components/status'
import type { CredentialCreated, CredentialView } from '../lib/types'

export default function ServiceIntegrationPage() {
  const { id } = useParams()
  const serviceId = Number(id)
  const { hasRole } = useAuth()
  const toast = useToast()
  const { data, loading, error, reload } = useApi(
    () => servicesApi.integration(serviceId),
    `integration-${serviceId}`,
  )
  const [created, setCreated] = useState<CredentialCreated | null>(null)
  const [name, setName] = useState('')
  const [creating, setCreating] = useState(false)

  if (!Number.isFinite(serviceId)) {
    return <ErrorState message="The service identifier in the URL is not valid." />
  }

  const create = async () => {
    setCreating(true)
    try {
      const result = await servicesApi.createCredential(serviceId, name.trim() || undefined)
      setCreated(result)
      setName('')
      toast.success('Credential created', 'Copy the key now; it will not be shown again.')
      reload()
    } catch (cause) {
      toast.error('Could not create credential', getErrorMessage(cause))
    } finally {
      setCreating(false)
    }
  }

  const copy = async (value: string) => {
    try {
      await navigator.clipboard.writeText(value)
      toast.success('Copied', 'Ingestion key copied to clipboard.')
    } catch {
      toast.error('Copy failed', 'Copy the key manually.')
    }
  }

  if (loading && !data) {
    return (
      <div className="space-y-6">
        <PageHeader title="Service integration" />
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

  return (
    <div className="space-y-6">
      <Link to={`/services/${serviceId}`} className="inline-flex items-center gap-1.5 text-xs text-mist hover:text-paper">
        <ArrowLeft className="h-3.5 w-3.5" /> Back to service
      </Link>

      <PageHeader
        eyebrow={data.service.owningTeam}
        title={`${data.service.name} integration`}
        description="Connect an application to OpsPilot through authenticated ingestion."
        actions={
          <div className="flex items-center gap-2">
            <HealthBadge value={data.service.healthStatus} />
            <EnvironmentBadge value={data.service.environment} />
          </div>
        }
      />

      <Card title="Connection status">
        <p className="text-sm text-paper">{data.connectionStatus}</p>
        <p className="mt-1 text-xs text-mist">{data.connectionDetail}</p>
        <p className="mt-3 text-xs text-mist">
          Last telemetry:{' '}
          {data.lastTelemetryAt ? formatRelative(data.lastTelemetryAt) : 'never'} · Events (24h):{' '}
          {data.telemetryEvents24h} · Metrics (24h): {data.metricSamples24h}
        </p>
        {data.lastIngestionError && (
          <p className="mt-2 text-xs text-danger">{data.lastIngestionError}</p>
        )}
      </Card>

      {created && (
        <Card title="New ingestion key (copy now)">
          <p className="text-xs text-mist">{created.warning}</p>
          <div className="mt-3 flex items-center gap-2">
            <Input value={created.token} readOnly />
            <Button variant="secondary" icon={Copy} onClick={() => copy(created.token)}>
              Copy
            </Button>
          </div>
          <p className="mt-2 font-mono text-[11px] text-mist">{created.tokenPrefix}…</p>
        </Card>
      )}

      {hasRole('ADMIN') && (
        <Card title="Create ingestion credential">
          <div className="flex flex-wrap items-end gap-3">
            <Field label="Label" htmlFor="cred-name" className="min-w-[200px] flex-1">
              <Input
                id="cred-name"
                placeholder="Default ingestion key"
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            <Button variant="primary" icon={Plus} loading={creating} onClick={create}>
              Create key
            </Button>
          </div>
        </Card>
      )}

      <Card title="Credentials" padded={false}>
        {data.credentials.length === 0 ? (
          <div className="p-5">
            <EmptyState
              icon={KeyRound}
              title="No credentials"
              description="Create an ingestion key to connect an application."
            />
          </div>
        ) : (
          <table className="data-table">
            <thead>
              <tr>
                <th>Name</th>
                <th>Prefix</th>
                <th>Created</th>
                <th>Last used</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {data.credentials.map((credential: CredentialView) => (
                <tr key={credential.id}>
                  <td>{credential.name}</td>
                  <td className="font-mono text-xs">{credential.tokenPrefix}…</td>
                  <td className="text-xs text-mist">{formatDateTime(credential.createdAt)}</td>
                  <td className="text-xs text-mist">
                    {credential.lastUsedAt ? formatRelative(credential.lastUsedAt) : 'Never'}
                  </td>
                  <td>{credential.active ? 'Active' : 'Revoked'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>

      <Card title="Integration instructions">
        <ol className="list-decimal space-y-1 pl-5 text-xs text-mist">
          {data.quickstart.map((line) => (
            <li key={line} className="font-mono">{line}</li>
          ))}
        </ol>
        <p className="mt-3 text-xs text-mist">Endpoint: {data.ingestionEndpoint}</p>
      </Card>
    </div>
  )
}
