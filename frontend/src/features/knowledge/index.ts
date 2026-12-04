import { BookOpen } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { PlaybookEditorPage } from './PlaybookEditorPage'
import { PlaybooksPage } from './PlaybooksPage'
import { PlaybookViewerPage } from './PlaybookViewerPage'

export { MarkdownView } from './MarkdownView'

/** Owned by the `knowledge` module. Add routes and nav items here only. Deep-link a section with `/playbooks/:id#s3`. */
export const knowledgeFeature: FeatureModule = {
  routes: [
    { path: '/playbooks', element: createElement(PlaybooksPage) },
    { path: '/playbooks/new', element: createElement(PlaybookEditorPage) },
    { path: '/playbooks/:playbookId', element: createElement(PlaybookViewerPage) },
    { path: '/playbooks/:playbookId/edit', element: createElement(PlaybookEditorPage) },
  ],
  nav: [{ to: '/playbooks', label: 'Playbooks', icon: BookOpen, order: 40 }],
}
