import { Flame } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { IncidentDetailPage } from './IncidentDetailPage'
import { IncidentsPage } from './IncidentsPage'

/** Owned by the `incidents` module. Add routes and nav items here only. */
export const incidentsFeature: FeatureModule = {
  routes: [
    { path: '/incidents', element: createElement(IncidentsPage) },
    { path: '/incidents/:incidentId', element: createElement(IncidentDetailPage) },
  ],
  nav: [{ to: '/incidents', label: 'Incidents', icon: Flame, order: 5 }],
}
