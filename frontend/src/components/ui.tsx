import {
  useEffect,
  type ButtonHTMLAttributes,
  type InputHTMLAttributes,
  type ReactNode,
  type SelectHTMLAttributes,
  type TextareaHTMLAttributes,
} from 'react'
import { createPortal } from 'react-dom'
import {
  AlertTriangle,
  ChevronLeft,
  ChevronRight,
  Inbox,
  Loader2,
  SearchX,
  ShieldAlert,
  X,
  type LucideIcon,
} from 'lucide-react'

export function cx(...values: Array<string | false | null | undefined>): string {
  return values.filter(Boolean).join(' ')
}

/* ------------------------------------------------------------------ buttons */

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'
type ButtonSize = 'sm' | 'md'

const buttonVariants: Record<ButtonVariant, string> = {
  primary:
    'bg-ember text-ink-950 hover:bg-ember-400 shadow-[0_12px_30px_-18px_rgba(255,92,26,0.9)] font-medium',
  secondary: 'border border-line bg-ink-800 text-paper hover:border-ember/40 hover:text-white',
  ghost: 'text-mist hover:bg-ink-800 hover:text-paper',
  danger: 'border border-red-500/30 bg-red-500/10 text-red-200 hover:bg-red-500/20',
}

const buttonSizes: Record<ButtonSize, string> = {
  sm: 'h-9 px-3 text-xs',
  md: 'h-10 px-4 text-sm',
}

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant
  size?: ButtonSize
  loading?: boolean
  icon?: LucideIcon
}

export function Button({
  variant = 'secondary',
  size = 'md',
  loading = false,
  icon: Icon,
  className,
  children,
  disabled,
  type = 'button',
  ...rest
}: ButtonProps) {
  return (
    <button
      type={type}
      disabled={disabled || loading}
      className={cx(
        'inline-flex items-center justify-center gap-2 rounded-xl transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ember/60 focus-visible:ring-offset-2 focus-visible:ring-offset-ink-950 disabled:cursor-not-allowed disabled:opacity-40',
        buttonVariants[variant],
        buttonSizes[size],
        className,
      )}
      {...rest}
    >
      {loading ? <Loader2 className="h-4 w-4 animate-spin" /> : Icon ? <Icon className="h-4 w-4" /> : null}
      {children}
    </button>
  )
}

/* ------------------------------------------------------------------- inputs */

interface FieldProps {
  label: string
  htmlFor?: string
  hint?: string
  error?: string
  required?: boolean
  className?: string
  children: ReactNode
}

export function Field({ label, htmlFor, hint, error, required, className, children }: FieldProps) {
  return (
    <div className={cx('space-y-1.5', className)}>
      <label htmlFor={htmlFor} className="flex items-baseline justify-between gap-2 text-xs font-medium text-paper/80">
        <span>
          {label}
          {required && <span className="ml-1 text-ember">*</span>}
        </span>
        {hint && !error && <span className="text-[11px] font-normal text-mist">{hint}</span>}
      </label>
      {children}
      {error && <p className="text-[11px] text-red-300">{error}</p>}
    </div>
  )
}

export function Input({ className, ...rest }: InputHTMLAttributes<HTMLInputElement>) {
  return <input className={cx('input-base', className)} {...rest} />
}

export function Select({ className, children, ...rest }: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <select className={cx('select-base', className)} {...rest}>
      {children}
    </select>
  )
}

export function Textarea({ className, ...rest }: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return <textarea className={cx('input-base min-h-[104px] resize-y', className)} {...rest} />
}

/* -------------------------------------------------------------------- cards */

interface CardProps {
  title?: string
  description?: string
  eyebrow?: string
  actions?: ReactNode
  children: ReactNode
  className?: string
  padded?: boolean
}

export function Card({ title, description, eyebrow, actions, children, className, padded = true }: CardProps) {
  return (
    <section className={cx('surface', className)}>
      {(title || actions || eyebrow) && (
        <header className="flex flex-wrap items-start justify-between gap-3 border-b border-line px-5 py-4">
          <div>
            {eyebrow && <p className="overline mb-1">{eyebrow}</p>}
            {title && <h2 className="font-display text-lg tracking-tight text-paper">{title}</h2>}
            {description && <p className="mt-1 text-xs leading-relaxed text-mist">{description}</p>}
          </div>
          {actions && <div className="flex items-center gap-2">{actions}</div>}
        </header>
      )}
      <div className={padded ? 'p-5' : undefined}>{children}</div>
    </section>
  )
}

type Tone = 'neutral' | 'success' | 'warning' | 'danger' | 'accent'

const badgeTones: Record<Tone, string> = {
  neutral: 'border-line bg-ink-800 text-mist',
  success: 'border-emerald-500/25 bg-emerald-500/10 text-emerald-300',
  warning: 'border-amber-400/25 bg-amber-400/10 text-amber-200',
  danger: 'border-red-500/25 bg-red-500/10 text-red-300',
  accent: 'border-ember/30 bg-ember/10 text-ember-400',
}

export function Badge({
  children,
  tone = 'neutral',
  dot = false,
  className,
}: {
  children: ReactNode
  tone?: Tone
  dot?: boolean
  className?: string
}) {
  return (
    <span
      className={cx(
        'inline-flex items-center gap-1.5 whitespace-nowrap rounded-full border px-2.5 py-0.5 text-[11px] font-medium',
        badgeTones[tone],
        className,
      )}
    >
      {dot && <span className="h-1.5 w-1.5 rounded-full bg-current" />}
      {children}
    </span>
  )
}

/* ------------------------------------------------------------------ headings */

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string
  title: string
  description?: string
  actions?: ReactNode
}) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-4 pb-2">
      <div className="min-w-0 max-w-2xl">
        {eyebrow && <p className="overline mb-2">{eyebrow}</p>}
        <h1 className="break-words font-display text-3xl tracking-tight text-paper sm:text-4xl">{title}</h1>
        {description && (
          <p className="mt-2 max-w-xl break-words text-sm leading-relaxed text-mist">{description}</p>
        )}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}

export function StatCard({
  label,
  value,
  hint,
  icon: Icon,
  accent = false,
}: {
  label: string
  value: ReactNode
  hint?: string
  icon?: LucideIcon
  accent?: boolean
}) {
  return (
    <div
      className={cx(
        'rounded-2xl border p-5 transition-colors',
        accent ? 'border-ember/30 bg-ember/[0.06]' : 'border-line bg-ink-900/60',
      )}
    >
      <div className="flex items-start justify-between gap-3">
        <p className="overline">{label}</p>
        {Icon && <Icon className={cx('h-4 w-4', accent ? 'text-ember' : 'text-mist')} />}
      </div>
      <p className="mt-4 font-display text-3xl leading-none tracking-tight text-paper">{value}</p>
      {hint && <p className="mt-2 text-[11px] leading-relaxed text-mist">{hint}</p>}
    </div>
  )
}

/* ------------------------------------------------------------------- states */

export function LoadingBlock({ rows = 3, label = 'Loading' }: { rows?: number; label?: string }) {
  return (
    <div className="space-y-3" role="status" aria-label={label}>
      {Array.from({ length: rows }).map((_, index) => (
        <div
          key={index}
          className="h-11 animate-pulse rounded-xl border border-line/60 bg-ink-800/60"
          style={{ animationDelay: `${index * 70}ms` }}
        />
      ))}
    </div>
  )
}

export function PageLoader() {
  return (
    <div className="flex min-h-[50vh] items-center justify-center" role="status">
      <div className="flex items-center gap-3 text-sm text-mist">
        <Loader2 className="h-4 w-4 animate-spin text-ember" />
        Loading workspace…
      </div>
    </div>
  )
}

export function EmptyState({
  title,
  description,
  icon: Icon = Inbox,
  action,
}: {
  title: string
  description?: string
  icon?: LucideIcon
  action?: ReactNode
}) {
  return (
    <div className="flex flex-col items-center justify-center px-6 py-14 text-center">
      <div className="mb-4 flex h-11 w-11 items-center justify-center rounded-full border border-line bg-ink-800">
        <Icon className="h-5 w-5 text-mist" />
      </div>
      <p className="font-display text-lg text-paper">{title}</p>
      {description && <p className="mt-2 max-w-sm text-xs leading-relaxed text-mist">{description}</p>}
      {action && <div className="mt-5">{action}</div>}
    </div>
  )
}

export function ErrorState({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div className="flex flex-col items-start gap-3 rounded-xl border border-red-500/25 bg-red-500/[0.06] p-5">
      <div className="flex items-center gap-2 text-sm font-medium text-red-200">
        <AlertTriangle className="h-4 w-4" />
        Something went wrong
      </div>
      <p className="text-xs leading-relaxed text-red-200/80">{message}</p>
      {onRetry && (
        <Button size="sm" variant="secondary" onClick={onRetry}>
          Try again
        </Button>
      )}
    </div>
  )
}

export function AccessDenied({ requiredRoles }: { requiredRoles?: string[] }) {
  return (
    <div className="mx-auto max-w-lg py-16 text-center">
      <div className="mx-auto mb-5 flex h-12 w-12 items-center justify-center rounded-full border border-red-500/25 bg-red-500/10">
        <ShieldAlert className="h-5 w-5 text-red-300" />
      </div>
      <h1 className="font-display text-2xl text-paper">Access restricted</h1>
      <p className="mt-2 text-sm leading-relaxed text-mist">
        This area is limited to {requiredRoles?.join(' or ') ?? 'authorized'} roles. Your session does not include the
        required permission, and the API enforces the same rule server-side.
      </p>
    </div>
  )
}

export function NoResults({ query }: { query?: string }) {
  return (
    <EmptyState
      icon={SearchX}
      title="No matching records"
      description={query ? `Nothing matched “${query}”. Adjust the filters and try again.` : 'Adjust the filters and try again.'}
    />
  )
}

/* -------------------------------------------------------------------- modal */

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  size = 'md',
}: {
  open: boolean
  onClose: () => void
  title: string
  description?: string
  children: ReactNode
  footer?: ReactNode
  size?: 'sm' | 'md' | 'lg' | 'xl'
}) {
  useEffect(() => {
    if (!open) return
    const handleKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', handleKey)
    const previous = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => {
      document.removeEventListener('keydown', handleKey)
      document.body.style.overflow = previous
    }
  }, [open, onClose])

  if (!open) return null

  const widths = { sm: 'max-w-md', md: 'max-w-xl', lg: 'max-w-3xl', xl: 'max-w-5xl' }

  return createPortal(
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 p-0 backdrop-blur-sm sm:items-center sm:p-6">
      <div
        className="absolute inset-0"
        onClick={onClose}
        aria-hidden="true"
      />
      <div
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className={cx(
          'relative flex max-h-[92vh] w-full flex-col overflow-hidden rounded-t-2xl border border-line bg-ink-900 shadow-panel animate-rise sm:rounded-2xl',
          widths[size],
        )}
      >
        <header className="flex items-start justify-between gap-4 border-b border-line px-5 py-4">
          <div>
            <h2 className="font-display text-xl tracking-tight text-paper">{title}</h2>
            {description && <p className="mt-1 text-xs leading-relaxed text-mist">{description}</p>}
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-mist transition-colors hover:bg-ink-800 hover:text-paper"
            aria-label="Close dialog"
          >
            <X className="h-4 w-4" />
          </button>
        </header>
        <div className="min-h-0 flex-1 overflow-y-auto px-5 py-5">{children}</div>
        {footer && <footer className="flex justify-end gap-2 border-t border-line px-5 py-4">{footer}</footer>}
      </div>
    </div>,
    document.body,
  )
}

export function ConfirmDialog({
  open,
  onClose,
  onConfirm,
  title,
  description,
  confirmLabel = 'Confirm',
  loading = false,
  destructive = false,
}: {
  open: boolean
  onClose: () => void
  onConfirm: () => void
  title: string
  description: string
  confirmLabel?: string
  loading?: boolean
  destructive?: boolean
}) {
  return (
    <Modal
      open={open}
      onClose={onClose}
      title={title}
      size="sm"
      footer={
        <>
          <Button variant="ghost" onClick={onClose} disabled={loading}>
            Cancel
          </Button>
          <Button
            variant={destructive ? 'danger' : 'primary'}
            onClick={onConfirm}
            loading={loading}
          >
            {confirmLabel}
          </Button>
        </>
      }
    >
      <p className="text-sm leading-relaxed text-mist">{description}</p>
    </Modal>
  )
}

/* --------------------------------------------------------------- pagination */

export function Pagination({
  page,
  totalPages,
  totalElements,
  onPageChange,
}: {
  page: number
  totalPages: number
  totalElements: number
  onPageChange: (page: number) => void
}) {
  if (totalElements === 0) return null
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 border-t border-line px-4 py-3">
      <p className="text-[11px] text-mist">
        Page {page + 1} of {Math.max(totalPages, 1)} · {totalElements} record{totalElements === 1 ? '' : 's'}
      </p>
      <div className="flex items-center gap-2">
        <Button
          size="sm"
          variant="ghost"
          onClick={() => onPageChange(page - 1)}
          disabled={page <= 0}
          icon={ChevronLeft}
        >
          Previous
        </Button>
        <Button
          size="sm"
          variant="ghost"
          onClick={() => onPageChange(page + 1)}
          disabled={page + 1 >= totalPages}
        >
          Next
          <ChevronRight className="h-4 w-4" />
        </Button>
      </div>
    </div>
  )
}

/* ------------------------------------------------------------------- extras */

export function ConfidenceBar({ value, label = 'Confidence' }: { value: number; label?: string }) {
  const safe = Math.max(0, Math.min(100, value))
  return (
    <div>
      <div className="flex items-baseline justify-between gap-3">
        <span className="overline">{label}</span>
        <span className="font-mono text-sm text-paper">{safe}%</span>
      </div>
      <div className="mt-2 h-1.5 overflow-hidden rounded-full bg-ink-700">
        <div
          className="h-full rounded-full bg-ember transition-all"
          style={{ width: `${safe}%` }}
        />
      </div>
    </div>
  )
}

export function Meta({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className="overline">{label}</dt>
      <dd className="mt-1 text-sm text-paper/90">{children}</dd>
    </div>
  )
}

export function Tabs({
  value,
  onChange,
  options,
}: {
  value: string
  onChange: (value: string) => void
  options: Array<{ value: string; label: string; count?: number }>
}) {
  return (
    <div className="flex flex-wrap gap-1 rounded-xl border border-line bg-ink-900/70 p-1">
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          onClick={() => onChange(option.value)}
          className={cx(
            'rounded-lg px-3 py-1.5 text-xs font-medium transition-colors',
            value === option.value ? 'bg-ink-700 text-paper' : 'text-mist hover:text-paper',
          )}
        >
          {option.label}
          {option.count !== undefined && (
            <span className="ml-1.5 rounded-full bg-ink-600 px-1.5 py-0.5 font-mono text-[10px] text-mist">
              {option.count}
            </span>
          )}
        </button>
      ))}
    </div>
  )
}

export function JsonBlock({ value }: { value: unknown }) {
  return (
    <pre className="max-h-80 overflow-auto rounded-xl border border-line bg-ink-950/80 p-4 font-mono text-[11px] leading-relaxed text-emerald-200/90">
      {JSON.stringify(value, null, 2)}
    </pre>
  )
}
