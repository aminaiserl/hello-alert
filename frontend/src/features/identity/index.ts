import { UserCog, Users } from 'lucide-react'
import type { FeatureModule } from '@/app/feature'
import { lazyRoute } from '@/app/lazy'

/** Owned by the `identity` module. Add routes and nav items here only. */
export const identityFeature: FeatureModule = {
  routes: [
    { path: '/teams', element: lazyRoute(() => import('./TeamsPage').then((m) => m.TeamsPage)) },
    {
      path: '/teams/:teamId',
      element: lazyRoute(() => import('./TeamDetailPage').then((m) => m.TeamDetailPage)),
    },
    { path: '/admin/users', element: lazyRoute(() => import('./UsersPage').then((m) => m.UsersPage)) },
  ],
  nav: [
    { to: '/teams', label: 'Teams', icon: Users, order: 10 },
    { to: '/admin/users', label: 'Users', icon: UserCog, order: 90, visible: (me) => me.isAdmin },
  ],
}
