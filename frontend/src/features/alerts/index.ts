import { Siren } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { AlertDetailPage } from './AlertDetailPage'
import { AlertsPage } from './AlertsPage'

export { SeverityBadge, StatusBadge } from './SeverityBadge'

/** Owned by the `alerts` module. Add routes and nav items here only. */
export const alertsFeature: FeatureModule = {
  routes: [
    { path: '/alerts', element: createElement(AlertsPage) },
    { path: '/alerts/:alertId', element: createElement(AlertDetailPage) },
  ],
  nav: [{ to: '/alerts', label: 'Alerts', icon: Siren, order: 0 }],
}
