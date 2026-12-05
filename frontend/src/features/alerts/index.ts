import { Siren } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyRoute } from '@/app/lazy'

export { SeverityBadge, StatusBadge } from './SeverityBadge'

/** Owned by the `alerts` module. Add routes and nav items here only. */
export const alertsFeature: FeatureModule = {
  routes: [
    { path: '/alerts', element: lazyRoute(() => import('./AlertsPage').then((m) => m.AlertsPage)) },
    {
      path: '/alerts/:alertId',
      element: lazyRoute(() => import('./AlertDetailPage').then((m) => m.AlertDetailPage)),
    },
  ],
  nav: [{ to: '/alerts', label: 'Alerts', icon: Siren, order: 0 }],
}
