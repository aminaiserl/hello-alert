import { Siren } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { AlertsPage } from './AlertsPage'

/** Owned by the `alerts` module. Add routes and nav items here only. */
export const alertsFeature: FeatureModule = {
  routes: [{ path: '/alerts', element: createElement(AlertsPage) }],
  nav: [{ to: '/alerts', label: 'Alerts', icon: Siren, order: 0 }],
}
