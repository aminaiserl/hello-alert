import { CalendarClock } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyRoute } from '@/app/lazy'

/** Owned by the `oncall` module. Add routes and nav items here only. */
export const oncallFeature: FeatureModule = {
  routes: [{ path: '/oncall', element: lazyRoute(() => import('./OncallPage').then((m) => m.OncallPage)) }],
  nav: [{ to: '/oncall', label: 'On-call', icon: CalendarClock, order: 30 }],
}
