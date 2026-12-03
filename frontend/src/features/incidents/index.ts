import { Flame } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { IncidentsPage } from './IncidentsPage'

/** Owned by the `incidents` module. Add routes and nav items here only. */
export const incidentsFeature: FeatureModule = {
  routes: [{ path: '/incidents', element: createElement(IncidentsPage) }],
  nav: [{ to: '/incidents', label: 'Incidents', icon: Flame, order: 5 }],
}
