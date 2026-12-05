import { FileText } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { PostmortemsPage } from './PostmortemsPage'

export { IncidentPostmortemPanel } from './IncidentPostmortemPanel'

/** Owned by the `postmortem` module. Add routes and nav items here only. */
export const postmortemFeature: FeatureModule = {
  routes: [{ path: '/postmortems', element: createElement(PostmortemsPage) }],
  nav: [{ to: '/postmortems', label: 'Postmortems', icon: FileText, order: 50 }],
}
