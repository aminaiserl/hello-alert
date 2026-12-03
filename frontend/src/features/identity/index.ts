import { Users } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { TeamsPage } from './TeamsPage'

/** Owned by the `identity` module. Add routes and nav items here only. */
export const identityFeature: FeatureModule = {
  routes: [{ path: '/teams', element: createElement(TeamsPage) }],
  nav: [{ to: '/teams', label: 'Teams', icon: Users, order: 10 }],
}
