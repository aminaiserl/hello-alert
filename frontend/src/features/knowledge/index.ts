import { BookOpen } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { PlaybooksPage } from './PlaybooksPage'

/** Owned by the `knowledge` module. Add routes and nav items here only. */
export const knowledgeFeature: FeatureModule = {
  routes: [{ path: '/playbooks', element: createElement(PlaybooksPage) }],
  nav: [{ to: '/playbooks', label: 'Playbooks', icon: BookOpen, order: 40 }],
}
