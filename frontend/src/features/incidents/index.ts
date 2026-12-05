import { Flame } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyRoute } from '@/app/lazy'

/** Owned by the `incidents` module. Add routes and nav items here only. */
export const incidentsFeature: FeatureModule = {
  routes: [
    { path: '/incidents', element: lazyRoute(() => import('./IncidentsPage').then((m) => m.IncidentsPage)) },
    {
      path: '/incidents/:incidentId',
      element: lazyRoute(() => import('./IncidentDetailPage').then((m) => m.IncidentDetailPage)),
    },
  ],
  nav: [{ to: '/incidents', label: 'Incidents', icon: Flame, order: 5 }],
}
