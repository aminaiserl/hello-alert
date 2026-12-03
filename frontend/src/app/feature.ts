import type { LucideIcon } from 'lucide-react'
import type { RouteObject } from 'react-router'
import type { Me } from '@/auth/AuthProvider'

export interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  /** Lower comes first in the sidebar. */
  order: number
  /** Hide the item for users that cannot use it. Defaults to visible. */
  visible?: (me: Me) => boolean
}

/**
 * Each feature folder (src/features/<module>/index.ts) exports one FeatureModule.
 * Routes are rendered inside the authenticated AppLayout; paths are absolute (e.g. '/alerts/:alertId').
 */
export interface FeatureModule {
  routes: RouteObject[]
  nav: NavItem[]
}
