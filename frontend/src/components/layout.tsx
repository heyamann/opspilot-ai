import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import {
  Activity,
  BadgeCheck,
  Bot,
  ClipboardCheck,
  FileSearch,
  History,
  LayoutDashboard,
  LogOut,
  Menu,
  Server,
  Settings,
  ShieldCheck,
  Siren,
  Users,
  X,
  type LucideIcon,
} from 'lucide-react'
import { useAuth } from '../context/AuthContext'
import { RoleBadge } from './status'
import { Badge, Button, cx } from './ui'
import { initials } from '../lib/format'
import type { Role } from '../lib/types'

interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  roles?: Role[]
  end?: boolean
}

const sections: Array<{ label: string; items: NavItem[] }> = [
  {
    label: 'Operations',
    items: [
      { to: '/', label: 'Dashboard', icon: LayoutDashboard, end: true },
      { to: '/services', label: 'Services', icon: Server },
      { to: '/incidents', label: 'Incidents', icon: Siren },
      { to: '/logs', label: 'Log explorer', icon: FileSearch },
    ],
  },
  {
    label: 'Intelligence',
    items: [
      { to: '/investigations', label: 'Investigation workspace', icon: Bot },
      { to: '/approvals', label: 'Approval center', icon: ClipboardCheck },
      { to: '/executions', label: 'Executions', icon: Activity, roles: ['ADMIN', 'ENGINEER'] },
    ],
  },
  {
    label: 'Governance',
    items: [
      { to: '/audit', label: 'Audit logs', icon: ShieldCheck, roles: ['ADMIN'] },
      { to: '/settings', label: 'Settings', icon: Settings },
    ],
  },
]

function Sidebar({ onNavigate }: { onNavigate: () => void }) {
  const { user } = useAuth()

  return (
    <div className="flex h-full flex-col">
      <div className="flex items-center gap-3 px-5 pb-6 pt-6">
        <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember text-sm font-bold text-ink-950">
          OP
        </div>
        <div>
          <p className="font-display text-lg leading-none tracking-tight text-paper">OpsPilot</p>
          <p className="mt-1 text-[10px] uppercase tracking-[0.24em] text-mist">Engineering Ops</p>
        </div>
      </div>

      <nav className="min-h-0 flex-1 space-y-6 overflow-y-auto px-3 pb-4">
        {sections.map((section) => {
          const items = section.items.filter(
            (item) => !item.roles || (user ? item.roles.includes(user.role) : false),
          )
          if (items.length === 0) return null
          return (
            <div key={section.label}>
              <p className="overline px-3 pb-2">{section.label}</p>
              <div className="space-y-0.5">
                {items.map((item) => (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    end={item.end}
                    onClick={onNavigate}
                    className={({ isActive }) =>
                      cx(
                        'group flex items-center gap-3 rounded-lg px-3 py-2 text-[13px] transition-colors',
                        isActive
                          ? 'bg-ink-800 text-paper'
                          : 'text-mist hover:bg-ink-850 hover:text-paper',
                      )
                    }
                  >
                    {({ isActive }) => (
                      <>
                        <span
                          className={cx(
                            'h-4 w-0.5 rounded-full transition-colors',
                            isActive ? 'bg-ember' : 'bg-transparent',
                          )}
                        />
                        <item.icon className={cx('h-4 w-4', isActive ? 'text-ember' : 'text-mist group-hover:text-paper/80')} />
                        <span className="truncate">{item.label}</span>
                      </>
                    )}
                  </NavLink>
                ))}
              </div>
            </div>
          )
        })}
      </nav>

      <div className="border-t border-line px-5 py-4">
        <div className="flex items-center gap-2 text-[10px] uppercase tracking-[0.18em] text-mist">
          <span className="h-1.5 w-1.5 rounded-full bg-ember" />
          Simulated environment
        </div>
        <p className="mt-2 text-[11px] leading-relaxed text-mist/80">
          v1.0.0 · Rule engine RULE_BASED_V1
        </p>
      </div>
    </div>
  )
}

const routeTitles: Array<[RegExp, string]> = [
  [/^\/$/, 'Operations overview'],
  [/^\/services\/\d+/, 'Service detail'],
  [/^\/services/, 'Service catalog'],
  [/^\/incidents\/\d+/, 'Incident detail'],
  [/^\/incidents/, 'Incident management'],
  [/^\/logs/, 'Log explorer'],
  [/^\/investigations/, 'Investigation workspace'],
  [/^\/approvals/, 'Approval center'],
  [/^\/executions/, 'Execution history'],
  [/^\/audit/, 'Audit logs'],
  [/^\/settings/, 'Settings'],
]

export function AppShell() {
  const { user, logout, hasRole } = useAuth()
  const [mobileOpen, setMobileOpen] = useState(false)
  const location = useLocation()
  const navigate = useNavigate()

  useEffect(() => {
    setMobileOpen(false)
  }, [location.pathname])

  const title = routeTitles.find(([pattern]) => pattern.test(location.pathname))?.[1] ?? 'OpsPilot'

  const handleLogout = async () => {
    await logout()
    navigate('/login', { replace: true })
  }

  return (
    <div className="flex min-h-screen">
      <aside className="hidden w-64 shrink-0 border-r border-line bg-ink-900/40 lg:block">
        <div className="sticky top-0 h-screen">
          <Sidebar onNavigate={() => setMobileOpen(false)} />
        </div>
      </aside>

      {mobileOpen && (
        <div className="fixed inset-0 z-40 lg:hidden">
          <div className="absolute inset-0 bg-black/70" onClick={() => setMobileOpen(false)} />
          <aside className="absolute inset-y-0 left-0 w-72 border-r border-line bg-ink-900 shadow-panel">
            <button
              type="button"
              onClick={() => setMobileOpen(false)}
              className="absolute right-3 top-5 rounded-lg p-2 text-mist hover:bg-ink-800 hover:text-paper"
              aria-label="Close navigation"
            >
              <X className="h-4 w-4" />
            </button>
            <Sidebar onNavigate={() => setMobileOpen(false)} />
          </aside>
        </div>
      )}

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 border-b border-line bg-ink-950/85 backdrop-blur">
          <div className="flex h-16 items-center justify-between gap-4 px-4 sm:px-6">
            <div className="flex min-w-0 items-center gap-3">
              <button
                type="button"
                onClick={() => setMobileOpen(true)}
                className="rounded-lg p-2 text-mist transition-colors hover:bg-ink-800 hover:text-paper lg:hidden"
                aria-label="Open navigation"
              >
                <Menu className="h-5 w-5" />
              </button>
              <div className="min-w-0">
                <p className="hidden text-[10px] uppercase tracking-[0.2em] text-mist sm:block">OpsPilot AI</p>
                <p className="truncate text-sm text-paper">{title}</p>
              </div>
            </div>

            <div className="flex items-center gap-2 sm:gap-3">
              <Badge tone="accent" className="hidden md:inline-flex">
                <span className="h-1.5 w-1.5 rounded-full bg-ember" />
                Demo data
              </Badge>
              {user && <RoleBadge value={user.role} />}
              <div className="flex items-center gap-2 border-l border-line pl-2 sm:pl-3">
                <div className="flex h-8 w-8 items-center justify-center rounded-full border border-line bg-ink-800 text-[11px] font-medium text-paper">
                  {initials(user?.fullName)}
                </div>
                <div className="hidden min-w-0 sm:block">
                  <p className="truncate text-xs font-medium text-paper">{user?.fullName}</p>
                  <p className="truncate text-[10px] text-mist">{user?.email}</p>
                </div>
              </div>
              <Button
                size="sm"
                variant="ghost"
                onClick={handleLogout}
                icon={LogOut}
                aria-label="Sign out"
                title="Sign out"
              >
                <span className="hidden sm:inline">Sign out</span>
              </Button>
            </div>
          </div>
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-8 sm:px-6 lg:px-8">
          <Outlet />
        </main>

        <footer className="border-t border-line px-4 py-5 sm:px-6 lg:px-8">
          <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-2 text-[11px] text-mist">
            <p>OpsPilot AI · simulated incident response for demonstration purposes</p>
            <div className="flex items-center gap-4">
              <span className="inline-flex items-center gap-1.5">
                <History className="h-3 w-3" /> Audit trail enabled
              </span>
              <span className="inline-flex items-center gap-1.5">
                <BadgeCheck className="h-3 w-3" /> Human approval required
              </span>
              {hasRole('ADMIN') && (
                <span className="inline-flex items-center gap-1.5">
                  <Users className="h-3 w-3" /> Admin controls active
                </span>
              )}
            </div>
          </div>
        </footer>
      </div>
    </div>
  )
}
