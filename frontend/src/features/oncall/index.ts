import { CalendarClock } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { OncallPage } from './OncallPage'

/** Owned by the `oncall` module. Add routes and nav items here only. */
export const oncallFeature: FeatureModule = {
  routes: [{ path: '/oncall', element: createElement(OncallPage) }],
  nav: [{ to: '/oncall', label: 'On-call', icon: CalendarClock, order: 30 }],
}
