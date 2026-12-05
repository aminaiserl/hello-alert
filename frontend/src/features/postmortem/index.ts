import { FileText } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyRoute } from '@/app/lazy'

export { IncidentPostmortemPanel } from './IncidentPostmortemPanel'

/** Owned by the `postmortem` module. Add routes and nav items here only. */
export const postmortemFeature: FeatureModule = {
  routes: [
    {
      path: '/postmortems',
      element: lazyRoute(() => import('./PostmortemsPage').then((m) => m.PostmortemsPage)),
    },
  ],
  nav: [{ to: '/postmortems', label: 'Postmortems', icon: FileText, order: 50 }],
}
