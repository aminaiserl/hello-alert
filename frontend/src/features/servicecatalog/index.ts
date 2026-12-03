import { Boxes } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { ServicesPage } from './ServicesPage'

/** Owned by the `servicecatalog` module. Add routes and nav items here only. */
export const servicecatalogFeature: FeatureModule = {
  routes: [{ path: '/services', element: createElement(ServicesPage) }],
  nav: [{ to: '/services', label: 'Services', icon: Boxes, order: 20 }],
}
