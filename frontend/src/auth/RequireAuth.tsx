import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import { useAuth } from './AuthProvider'

export function RequireAuth({ children }: { children: ReactNode }) {
  const { me, isLoading } = useAuth()
  const location = useLocation()
  if (isLoading) return <div className="p-8 text-sm text-muted-foreground">Loading…</div>
  if (!me) return <Navigate to="/login" replace state={{ from: location.pathname }} />
  return children
}
