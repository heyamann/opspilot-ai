import { describe, expect, it } from 'vitest'
import { incidentSchema, loginSchema, passwordPolicy, registerSchema } from '../lib/validation'

describe('validation schemas', () => {
  it('accepts a valid login payload', () => {
    expect(loginSchema.safeParse({ email: 'admin@opspilot.dev', password: 'secret' }).success).toBe(true)
  })

  it('rejects an invalid email', () => {
    const result = loginSchema.safeParse({ email: 'not-an-email', password: 'secret' })
    expect(result.success).toBe(false)
  })

  it('enforces the password policy', () => {
    expect(passwordPolicy.safeParse('short').success).toBe(false)
    expect(passwordPolicy.safeParse('alllowercase123!').success).toBe(false)
    expect(passwordPolicy.safeParse('ValidPassword123!').success).toBe(true)
  })

  it('requires matching registration passwords', () => {
    const result = registerSchema.safeParse({
      fullName: 'Maya Rodriguez',
      email: 'maya@opspilot.dev',
      password: 'ValidPassword123!',
      confirmPassword: 'DifferentPassword123!',
    })
    expect(result.success).toBe(false)
    if (!result.success) {
      expect(result.error.issues[0].path).toContain('confirmPassword')
    }
  })

  it('requires a service when opening an incident', () => {
    const result = incidentSchema.safeParse({
      title: 'Database saturation',
      description: 'Connections exhausted under load',
      severity: 'HIGH',
      serviceId: '',
    })
    expect(result.success).toBe(false)
  })
})
