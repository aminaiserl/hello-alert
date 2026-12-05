import { BookOpen } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyComponent, lazyRoute } from '@/app/lazy'

/**
 * Renders untrusted Markdown. Loaded on first use: `react-markdown` is large, so it stays out of the main
 * bundle (as do the playbook pages below).
 */
export const MarkdownView = lazyComponent(() => import('./MarkdownView').then((m) => m.MarkdownView))

/** Owned by the `knowledge` module. Add routes and nav items here only. Deep-link a section with `/playbooks/:id#s3`. */
export const knowledgeFeature: FeatureModule = {
  routes: [
    { path: '/playbooks', element: lazyRoute(() => import('./PlaybooksPage').then((m) => m.PlaybooksPage)) },
    {
      path: '/playbooks/new',
      element: lazyRoute(() => import('./PlaybookEditorPage').then((m) => m.PlaybookEditorPage)),
    },
    {
      path: '/playbooks/:playbookId',
      element: lazyRoute(() => import('./PlaybookViewerPage').then((m) => m.PlaybookViewerPage)),
    },
    {
      path: '/playbooks/:playbookId/edit',
      element: lazyRoute(() => import('./PlaybookEditorPage').then((m) => m.PlaybookEditorPage)),
    },
  ],
  nav: [{ to: '/playbooks', label: 'Playbooks', icon: BookOpen, order: 40 }],
}
