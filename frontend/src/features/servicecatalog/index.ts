import { Boxes } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyRoute } from '@/app/lazy'

export { ServicePicker, type ServicePickerProps } from './ServicePicker'
export { useServices, type Service } from './api'

/** Owned by the `servicecatalog` module. Add routes and nav items here only. */
export const servicecatalogFeature: FeatureModule = {
  routes: [
    { path: '/services', element: lazyRoute(() => import('./ServicesPage').then((m) => m.ServicesPage)) },
  ],
  nav: [{ to: '/services', label: 'Services', icon: Boxes, order: 20 }],
}
