import { useEffect, useState, type FormEvent } from 'react'
import { servicesApi } from '../lib/api'
import { getErrorMessage } from '../lib/api'
import type { ServiceSummary } from '../lib/types'
import { collectErrors, serviceSchema } from '../lib/validation'
import { useToast } from '../context/ToastContext'
import { Button, Field, Input, Modal, Select, Textarea } from './ui'

export function ServiceFormModal({
  open,
  onClose,
  initial,
  onSaved,
}: {
  open: boolean
  onClose: () => void
  initial?: ServiceSummary | null
  onSaved: (service: ServiceSummary) => void
}) {
  const toast = useToast()
  const [values, setValues] = useState({
    name: '',
    description: '',
    environment: 'PRODUCTION' as 'PRODUCTION' | 'STAGING' | 'DEVELOPMENT',
    owningTeam: '',
  })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (!open) return
    setErrors({})
    setValues(
      initial
        ? {
            name: initial.name,
            description: initial.description,
            environment: initial.environment,
            owningTeam: initial.owningTeam,
          }
        : { name: '', description: '', environment: 'PRODUCTION', owningTeam: '' },
    )
  }, [open, initial])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const parsed = serviceSchema.safeParse(values)
    if (!parsed.success) {
      setErrors(collectErrors(parsed))
      return
    }
    setErrors({})
    setSaving(true)
    try {
      const saved = initial
        ? await servicesApi.update(initial.id, parsed.data)
        : await servicesApi.create(parsed.data)
      toast.success(initial ? 'Service updated' : 'Service created', `${saved.name} · ${saved.environment}`)
      onSaved(saved)
    } catch (error) {
      toast.error('Could not save the service', getErrorMessage(error))
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={initial ? 'Edit service' : 'Register a service'}
      description="Only administrators can modify the service catalog. Changes are written to PostgreSQL and audited."
      footer={
        <>
          <Button variant="ghost" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" form="service-form" variant="primary" loading={saving}>
            {initial ? 'Save changes' : 'Create service'}
          </Button>
        </>
      }
    >
      <form id="service-form" onSubmit={submit} className="space-y-4" noValidate>
        <Field label="Service name" htmlFor="service-name" error={errors.name} hint="lower-case-with-hyphens" required>
          <Input
            id="service-name"
            placeholder="payment-service"
            value={values.name}
            onChange={(event) => setValues((current) => ({ ...current, name: event.target.value }))}
            autoComplete="off"
          />
        </Field>

        <Field label="Description" htmlFor="service-description" error={errors.description} required>
          <Textarea
            id="service-description"
            placeholder="What this service owns and who depends on it."
            value={values.description}
            onChange={(event) => setValues((current) => ({ ...current, description: event.target.value }))}
          />
        </Field>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Environment" htmlFor="service-environment" error={errors.environment} required>
            <Select
              id="service-environment"
              value={values.environment}
              onChange={(event) =>
                setValues((current) => ({
                  ...current,
                  environment: event.target.value as typeof current.environment,
                }))
              }
            >
              <option value="PRODUCTION">Production</option>
              <option value="STAGING">Staging</option>
              <option value="DEVELOPMENT">Development</option>
            </Select>
          </Field>

          <Field label="Owning team" htmlFor="service-team" error={errors.owningTeam} required>
            <Input
              id="service-team"
              placeholder="Payments Platform"
              value={values.owningTeam}
              onChange={(event) => setValues((current) => ({ ...current, owningTeam: event.target.value }))}
            />
          </Field>
        </div>
      </form>
    </Modal>
  )
}
