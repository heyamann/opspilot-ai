import { createContext, useCallback, useContext, useRef, useState, type ReactNode } from 'react'
import { AlertTriangle, CheckCircle2, Info, X } from 'lucide-react'

type ToastKind = 'success' | 'error' | 'info'

interface Toast {
  id: number
  kind: ToastKind
  title: string
  description?: string
}

interface ToastContextValue {
  push: (kind: ToastKind, title: string, description?: string) => void
  success: (title: string, description?: string) => void
  error: (title: string, description?: string) => void
  info: (title: string, description?: string) => void
}

const ToastContext = createContext<ToastContextValue | null>(null)

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([])
  const counter = useRef(0)

  const dismiss = useCallback((id: number) => {
    setToasts((current) => current.filter((toast) => toast.id !== id))
  }, [])

  const push = useCallback(
    (kind: ToastKind, title: string, description?: string) => {
      const id = ++counter.current
      setToasts((current) => [...current, { id, kind, title, description }])
      window.setTimeout(() => dismiss(id), 5500)
    },
    [dismiss],
  )

  const success = useCallback(
    (title: string, description?: string) => push('success', title, description),
    [push],
  )
  const error = useCallback(
    (title: string, description?: string) => push('error', title, description),
    [push],
  )
  const info = useCallback((title: string, description?: string) => push('info', title, description), [push])

  return (
    <ToastContext.Provider value={{ push, success, error, info }}>
      {children}
      <div
        className="pointer-events-none fixed bottom-5 right-5 z-[60] flex w-[min(92vw,380px)] flex-col gap-2"
        aria-live="polite"
        aria-atomic="false"
      >
        {toasts.map((toast) => (
          <div
            key={toast.id}
            role="status"
            className="pointer-events-auto flex items-start gap-3 rounded-xl border border-line bg-ink-850/95 p-4 shadow-panel backdrop-blur animate-rise"
          >
            {toast.kind === 'success' && <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" />}
            {toast.kind === 'error' && <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-400" />}
            {toast.kind === 'info' && <Info className="mt-0.5 h-4 w-4 shrink-0 text-ember-400" />}
            <div className="min-w-0 flex-1">
              <p className="text-sm font-medium text-paper">{toast.title}</p>
              {toast.description && <p className="mt-1 text-xs leading-relaxed text-mist">{toast.description}</p>}
            </div>
            <button
              type="button"
              onClick={() => dismiss(toast.id)}
              className="rounded p-0.5 text-mist transition-colors hover:text-paper"
              aria-label="Dismiss notification"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast(): ToastContextValue {
  const context = useContext(ToastContext)
  if (!context) {
    throw new Error('useToast must be used inside ToastProvider')
  }
  return context
}
