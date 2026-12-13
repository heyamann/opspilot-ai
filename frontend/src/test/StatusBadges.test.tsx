import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import {
  ApprovalStatusBadge,
  HealthBadge,
  IncidentStatusBadge,
  RiskBadge,
  SeverityBadge,
} from '../components/status'

describe('status badges', () => {
  it('renders health and severity labels', () => {
    render(
      <div>
        <HealthBadge value="DEGRADED" />
        <SeverityBadge value="CRITICAL" />
        <IncidentStatusBadge value="MITIGATING" />
        <RiskBadge value="HIGH" />
        <ApprovalStatusBadge value="PENDING" />
      </div>,
    )

    expect(screen.getByText('Degraded')).toBeInTheDocument()
    expect(screen.getByText('Critical')).toBeInTheDocument()
    expect(screen.getByText('Mitigating')).toBeInTheDocument()
    expect(screen.getByText('High risk')).toBeInTheDocument()
    expect(screen.getByText('Pending')).toBeInTheDocument()
  })
})
