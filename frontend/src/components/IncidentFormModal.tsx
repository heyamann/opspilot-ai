import { useEffect, useState, type FormEvent } from 'react'
import { incidentsApi, getErrorMessage } from '../lib/api'
import type { IncidentDetail, ServiceSummary, UserSummary } from '../lib/types'
import { collectErrors, incidentSchema } from '../lib/validation'
import { useToast } from '../context/ToastContext'
import { Button, Field, Input, Modal, Select, Textarea } from './ui'

export function IncidentFormModal({
  open,
  onClose,
  services,
  engineers,
  onCreated,
}: {
  open: boolean
  onClose: () => void
  services: ServiceSummary[]
  engineers: UserSummary[]
  onCreated: (detail: IncidentDetail) => void
}) {
  const toast = useToast()
  const [values, setValues] = useState({
    title: '',
    description: '',
    severity: 'MEDIUM' as 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL',
    serviceId: '',
    assigneeId: '',
  })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (!open) return
    setValues({
      title: '',
      description: '',
      severity: 'MEDIUM',
      serviceId: services.length > 0 ? String(services[0].id) : '',
      assigneeId: '',
    })
    setErrors({})
  }, [open, services])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const parsed = incidentSchema.safeParse(values)
    if (!parsed.success) {
      setErrors(collectErrors(parsed))
      return
    }
    setErrors({})
    setSaving(true)
    try {
      const detail = await incidentsApi.create({
        title: parsed.data.title,
        description: parsed.data.description,
        severity: parsed.data.severity,
        serviceId: Number(parsed.data.serviceId),
        assigneeId: parsed.data.assigneeId ? Number(parsed.data.assigneeId) : null,
      })
      toast.success('Incident opened', `${detail.incident.reference} · ${detail.incident.severity}`)
      onCreated(detail)
    } catch (error) {
      toast.error('Could not open the incident', getErrorMessage(error))
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Open an incident"
      description="Engineers and administrators can open incidents. New incidents start in the OPEN state."
      size="lg"
      footer={
        <>
          <Button variant="ghost" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" form="incident-form" variant="primary" loading={saving}>
            Open incident
          </Button>
        </>
      }
    >
      <form id="incident-form" onSubmit={submit} className="space-y-4" noValidate>
        <Field label="Title" htmlFor="incident-title" error={errors.title} required>
          <Input
            id="incident-title"
            placeholder="Payment authorisation failures under load"
            value={values.title}
            onChange={(event) => setValues((current) => ({ ...current, title: event.target.value }))}
          />
        </Field>

        <Field label="Description" htmlFor="incident-description" error={errors.description} required>
          <Textarea
            id="incident-description"
            placeholder="Customer impact, observed symptoms and when the problem started."
            value={values.description}
            onChange={(event) => setValues((current) => ({ ...current, description: event.target.value }))}
          />
        </Field>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Severity" htmlFor="incident-severity" error={errors.severity} required>
            <Select
              id="incident-severity"
              value={values.severity}
              onChange={(event) =>
                setValues((current) => ({
                  ...current,
                  severity: event.target.value as typeof current.severity,
                }))
              }
            >
              <option value="LOW">Low</option>
              <option value="MEDIUM">Medium</option>
              <option value="HIGH">High</option>
              <option value="CRITICAL">Critical</option>
            </Select>
          </Field>

          <Field label="Affected service" htmlFor="incident-service" error={errors.serviceId} required>
            <Select
              id="incident-service"
              value={values.serviceId}
              onChange={(event) => setValues((current) => ({ ...current, serviceId: event.target.value }))}
            >
              <option value="">Select a service</option>
              {services.map((service) => (
                <option key={service.id} value={service.id}>
                  {service.name}
                </option>
              ))}
            </Select>
          </Field>
        </div>

        <Field
          label="Assign engineer"
          htmlFor="incident-assignee"
          hint="Optional · can be reassigned later"
          error={errors.assigneeId}
        >
          <Select
            id="incident-assignee"
            value={values.assigneeId}
            onChange={(event) => setValues((current) => ({ ...current, assigneeId: event.target.value }))}
          >
            <option value="">Unassigned</option>
            {engineers.map((engineer) => (
              <option key={engineer.id} value={engineer.id}>
                {engineer.fullName} ({engineer.role})
              </option>
            ))}
          </Select>
        </Field>
      </form>
    </Modal>
  )
}
