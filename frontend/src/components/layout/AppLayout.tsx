import { LogOut, Moon, Sun } from 'lucide-react'
import { useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { features } from '@/app/features'
import { useAuth, useMe } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { NotificationBell } from '@/features/alerts/NotificationBell'
import { cn } from '@/lib/utils'

export function AppLayout() {
  const me = useMe()
  const { logout } = useAuth()
  const [dark, setDark] = useState(() => document.documentElement.classList.contains('dark'))
  const nav = features
    .flatMap((f) => f.nav)
    .filter((item) => item.visible?.(me) ?? true)
    .sort((a, b) => a.order - b.order)

  function toggleTheme() {
    document.documentElement.classList.toggle('dark')
    localStorage.setItem('helloalert.theme', dark ? 'light' : 'dark')
    setDark(!dark)
  }

  return (
    <div className="flex min-h-svh">
      <aside className="flex w-56 shrink-0 flex-col border-r bg-sidebar text-sidebar-foreground">
        <div className="px-4 py-4 text-lg font-semibold tracking-tight">helloAlert</div>
        <nav className="flex flex-1 flex-col gap-0.5 px-2" aria-label="Main">
          {nav.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) =>
                cn(
                  'flex items-center gap-2 rounded-md px-3 py-2 text-sm hover:bg-sidebar-accent',
                  isActive && 'bg-sidebar-accent font-medium',
                )
              }
            >
              <item.icon className="size-4" />
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="border-t p-3 text-xs">
          <div className="truncate font-medium">{me.fullName}</div>
          <div className="truncate text-muted-foreground">{me.email}</div>
        </div>
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-12 items-center justify-end gap-1 border-b px-4">
          <NotificationBell />
          <Button variant="ghost" size="icon" aria-label="Toggle theme" onClick={toggleTheme}>
            {dark ? <Sun className="size-4" /> : <Moon className="size-4" />}
          </Button>
          <Button variant="ghost" size="icon" aria-label="Sign out" onClick={logout}>
            <LogOut className="size-4" />
          </Button>
        </header>
        <main className="flex-1 overflow-auto p-6">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
