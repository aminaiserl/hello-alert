import { UserCog, Users } from 'lucide-react'
import { createElement } from 'react'
import type { FeatureModule } from '@/app/feature'
import { TeamDetailPage } from './TeamDetailPage'
import { TeamsPage } from './TeamsPage'
import { UsersPage } from './UsersPage'

/** Owned by the `identity` module. Add routes and nav items here only. */
export const identityFeature: FeatureModule = {
  routes: [
    { path: '/teams', element: createElement(TeamsPage) },
    { path: '/teams/:teamId', element: createElement(TeamDetailPage) },
    { path: '/admin/users', element: createElement(UsersPage) },
  ],
  nav: [
    { to: '/teams', label: 'Teams', icon: Users, order: 10 },
    { to: '/admin/users', label: 'Users', icon: UserCog, order: 90, visible: (me) => me.isAdmin },
  ],
}
