import { useQuery } from '@tanstack/react-query'
import { api, unwrap } from '@/api/client'
import { useMe } from '@/auth/AuthProvider'

export interface TeamOption {
  teamId: string
  teamName: string
}

/** Teams to filter by: the user's own teams, or every team for the administrator. */
export function useTeamOptions(): TeamOption[] {
  const me = useMe()
  const allTeams = useQuery({
    queryKey: ['alerts', 'teams'],
    queryFn: () => unwrap(api.GET('/api/v1/teams')),
    enabled: me.isAdmin,
  })
  const teams = me.isAdmin
    ? (allTeams.data ?? []).map((t) => ({ teamId: t.id, teamName: t.name }))
    : me.teams.map((t) => ({ teamId: t.teamId, teamName: t.teamName }))
  return teams.sort((a, b) => a.teamName.localeCompare(b.teamName))
}

/** Whether the user may handle (acknowledge, resolve, open incidents for) work of [teamId]. */
export function useCanHandle(): (teamId: string) => boolean {
  const me = useMe()
  return (teamId) => me.isAdmin || me.teams.some((t) => t.teamId === teamId)
}

export function formatTime(iso: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}

export const nativeSelectClass =
  'h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm shadow-xs outline-none focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50 dark:bg-input/30'
