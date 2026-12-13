import { z } from 'zod'

export const passwordPolicy = z
  .string()
  .min(12, 'Use at least 12 characters')
  .max(72, 'Use at most 72 characters')
  .regex(/[a-z]/, 'Include a lower case letter')
  .regex(/[A-Z]/, 'Include an upper case letter')
  .regex(/\d/, 'Include a number')
  .regex(/[^A-Za-z0-9]/, 'Include a symbol')

export const loginSchema = z.object({
  email: z.string().min(1, 'Email is required').email('Enter a valid email address'),
  password: z.string().min(1, 'Password is required'),
})

export const registerSchema = z
  .object({
    fullName: z.string().min(2, 'Enter your full name').max(120, 'Name is too long'),
    email: z.string().min(1, 'Email is required').email('Enter a valid email address'),
    password: passwordPolicy,
    confirmPassword: z.string().min(1, 'Confirm your password'),
  })
  .refine((values) => values.password === values.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Passwords do not match',
  })

export const changePasswordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Current password is required'),
    newPassword: passwordPolicy,
    confirmPassword: z.string().min(1, 'Confirm the new password'),
  })
  .refine((values) => values.newPassword === values.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Passwords do not match',
  })

export const serviceSchema = z.object({
  name: z
    .string()
    .min(2, 'Name is required')
    .max(120, 'Name must be 120 characters or fewer')
    .regex(/^[a-z0-9][a-z0-9-]*$/, 'Use lower case letters, numbers and hyphens'),
  description: z.string().min(10, 'Describe the service').max(1000, 'Description is too long'),
  environment: z.enum(['PRODUCTION', 'STAGING', 'DEVELOPMENT']),
  owningTeam: z.string().min(2, 'Owning team is required').max(120, 'Team name is too long'),
})

export const incidentSchema = z.object({
  title: z.string().min(5, 'Give the incident a clear title').max(200, 'Title is too long'),
  description: z.string().min(10, 'Describe the impact').max(4000, 'Description is too long'),
  severity: z.enum(['LOW', 'MEDIUM', 'HIGH', 'CRITICAL']),
  serviceId: z.string().min(1, 'Select the affected service'),
  assigneeId: z.string().optional(),
})

export const incidentEditSchema = z.object({
  title: z.string().min(5, 'Give the incident a clear title').max(200, 'Title is too long'),
  description: z.string().min(10, 'Describe the impact').max(4000, 'Description is too long'),
  severity: z.enum(['LOW', 'MEDIUM', 'HIGH', 'CRITICAL']),
})

export const rejectionSchema = z.object({
  reason: z.string().min(5, 'Explain why this action is rejected').max(500, 'Reason is too long'),
})

export type FieldErrors = Record<string, string>

export function collectErrors(result: z.SafeParseReturnType<unknown, unknown>): FieldErrors {
  if (result.success) return {}
  const errors: FieldErrors = {}
  for (const issue of result.error.issues) {
    const key = issue.path.length > 0 ? issue.path.join('.') : 'form'
    if (!errors[key]) {
      errors[key] = issue.message
    }
  }
  return errors
}
