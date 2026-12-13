import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { ArrowRight, Eye, EyeOff, KeyRound, LockKeyhole, ShieldCheck, Sparkles } from 'lucide-react'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { getErrorMessage } from '../lib/api'
import { collectErrors, loginSchema } from '../lib/validation'
import { Button, Field, Input } from '../components/ui'

const demoAccounts = [
  {
    role: 'Administrator',
    detail: 'Approvals, audit, user management',
    email: 'admin@opspilot.dev',
    password: 'Admin!Demo2026',
  },
  {
    role: 'Engineer',
    detail: 'Investigate and request remediation',
    email: 'engineer@opspilot.dev',
    password: 'Engineer!Demo2026',
  },
  {
    role: 'Viewer',
    detail: 'Read-only operational access',
    email: 'viewer@opspilot.dev',
    password: 'Viewer!Demo2026',
  },
]

export default function LoginPage() {
  const { login } = useAuth()
  const toast = useToast()
  const navigate = useNavigate()
  const location = useLocation()
  const from = (location.state as { from?: string } | null)?.from ?? '/'

  const [values, setValues] = useState({ email: '', password: '' })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [showPassword, setShowPassword] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    const parsed = loginSchema.safeParse(values)
    if (!parsed.success) {
      setErrors(collectErrors(parsed))
      return
    }
    setErrors({})
    setSubmitting(true)
    try {
      const user = await login(parsed.data.email, parsed.data.password)
      toast.success(`Signed in as ${user.fullName}`, `Role ${user.role}`)
      navigate(from, { replace: true })
    } catch (error) {
      setFormError(getErrorMessage(error))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="grid min-h-screen lg:grid-cols-[1.05fr_1fr]">
      <section className="relative hidden flex-col justify-between overflow-hidden border-r border-line px-12 py-10 lg:flex">
        <div className="pointer-events-none absolute -right-32 top-10 h-80 w-80 rounded-full bg-ember/10 blur-3xl" />
        <div className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember text-sm font-bold text-ink-950">
            OP
          </div>
          <div>
            <p className="font-display text-lg leading-none text-paper">OpsPilot AI</p>
            <p className="mt-1 text-[10px] uppercase tracking-[0.24em] text-mist">Engineering operations copilot</p>
          </div>
        </div>

        <div className="max-w-xl">
          <p className="overline mb-4">Enterprise incident response</p>
          <h1 className="font-display text-5xl leading-[1.04] tracking-tight text-paper xl:text-6xl">
            Operate with evidence.
            <br />
            Remediate with permission.
          </h1>
          <p className="mt-5 max-w-md text-sm leading-relaxed text-mist">
            Monitor simulated services, investigate incidents with a deterministic rule engine, and execute
            remediation only after an independent human approval.
          </p>

          <ul className="mt-9 space-y-4">
            {[
              { icon: Sparkles, text: 'Rule-based diagnosis with cited evidence, never random output.' },
              { icon: ShieldCheck, text: 'Separation of duties: requesters can never approve their own action.' },
              { icon: KeyRound, text: 'Role-aware access enforced by the API, not only by the interface.' },
            ].map((item) => (
              <li key={item.text} className="flex items-start gap-3 text-sm text-paper/85">
                <span className="mt-0.5 flex h-6 w-6 items-center justify-center rounded-lg border border-line bg-ink-800">
                  <item.icon className="h-3.5 w-3.5 text-ember" />
                </span>
                {item.text}
              </li>
            ))}
          </ul>
        </div>

        <p className="max-w-md text-[11px] leading-relaxed text-mist">
          All infrastructure, logs and incidents in this application are simulated. No production system is
          connected, read or modified.
        </p>
      </section>

      <section className="flex items-center justify-center px-5 py-10 sm:px-10">
        <div className="w-full max-w-md">
          <div className="mb-8 flex items-center gap-3 lg:hidden">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember text-sm font-bold text-ink-950">
              OP
            </div>
            <p className="font-display text-lg text-paper">OpsPilot AI</p>
          </div>

          <p className="overline mb-2">Welcome back</p>
          <h2 className="font-display text-3xl tracking-tight text-paper">Sign in to the control center</h2>
          <p className="mt-2 text-sm text-mist">Use a demo account or your own registered credentials.</p>

          <form onSubmit={submit} className="mt-8 space-y-4" noValidate>
            {formError && (
              <div className="rounded-xl border border-red-500/25 bg-red-500/[0.07] px-4 py-3 text-xs leading-relaxed text-red-200">
                {formError}
              </div>
            )}

            <Field label="Work email" htmlFor="email" error={errors.email} required>
              <Input
                id="email"
                type="email"
                autoComplete="email"
                placeholder="you@company.com"
                value={values.email}
                onChange={(event) => setValues((current) => ({ ...current, email: event.target.value }))}
              />
            </Field>

            <Field label="Password" htmlFor="password" error={errors.password} required>
              <div className="relative">
                <Input
                  id="password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  placeholder="••••••••••••"
                  className="pr-11"
                  value={values.password}
                  onChange={(event) => setValues((current) => ({ ...current, password: event.target.value }))}
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((value) => !value)}
                  className="absolute right-1 top-1 flex h-8 w-8 items-center justify-center rounded-lg text-mist transition-colors hover:text-paper"
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </Field>

            <Button type="submit" variant="primary" className="w-full" loading={submitting}>
              Sign in
              <ArrowRight className="h-4 w-4" />
            </Button>
          </form>

          <p className="mt-5 text-center text-xs text-mist">
            New to OpsPilot?{' '}
            <Link to="/register" className="text-paper underline decoration-ember/60 underline-offset-4">
              Create an account
            </Link>
          </p>

          <div className="mt-9 rounded-2xl border border-line bg-ink-900/60 p-4">
            <div className="mb-3 flex items-center justify-between">
              <p className="overline">Demo credentials</p>
              <LockKeyhole className="h-3.5 w-3.5 text-mist" />
            </div>
            <div className="space-y-1.5">
              {demoAccounts.map((account) => (
                <button
                  key={account.email}
                  type="button"
                  onClick={() => setValues({ email: account.email, password: account.password })}
                  className="flex w-full items-center justify-between gap-3 rounded-lg px-2.5 py-2 text-left transition-colors hover:bg-ink-800"
                >
                  <span>
                    <span className="block text-xs font-medium text-paper">{account.role}</span>
                    <span className="block text-[10px] text-mist">{account.detail}</span>
                  </span>
                  <span className="font-mono text-[10px] text-mist">{account.email}</span>
                </button>
              ))}
            </div>
            <p className="mt-3 border-t border-line pt-3 text-[10px] leading-relaxed text-mist">
              Demonstration credentials only. Disable demo seeding and rotate every account before any real
              deployment.
            </p>
          </div>
        </div>
      </section>
    </div>
  )
}
