import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, unwrap, type Schemas } from '@/api/client'
import { useMe } from '@/auth/AuthProvider'

export type Playbook = Schemas['Playbook']
export type PlaybookSummary = Schemas['PlaybookSummary']
export type PlaybookRequest = Schemas['PlaybookRequest']
export type KnowledgeHit = Schemas['KnowledgeHit']

export const knowledgeKeys = {
  all: ['knowledge'] as const,
  list: (teamId: string, serviceId: string) => ['knowledge', 'list', teamId, serviceId] as const,
  playbook: (playbookId: string) => ['knowledge', 'playbook', playbookId] as const,
  teams: ['knowledge', 'teams'] as const,
}

export interface TeamOption {
  teamId: string
  teamName: string
  canManage: boolean
}

/** Teams whose playbooks the user can open: their own teams, or every team for the administrator. */
export function useTeamOptions(): { teams: TeamOption[]; isPending: boolean } {
  const me = useMe()
  const allTeams = useQuery({
    queryKey: knowledgeKeys.teams,
    queryFn: () => unwrap(api.GET('/api/v1/teams')),
    enabled: me.isAdmin,
  })
  if (me.isAdmin) {
    const teams = (allTeams.data ?? [])
      .map((t) => ({ teamId: t.id, teamName: t.name, canManage: true }))
      .sort((a, b) => a.teamName.localeCompare(b.teamName))
    return { teams, isPending: allTeams.isPending }
  }
  const teams = me.teams
    .map((t) => ({ teamId: t.teamId, teamName: t.teamName, canManage: t.role === 'OWNER' }))
    .sort((a, b) => a.teamName.localeCompare(b.teamName))
  return { teams, isPending: false }
}

export function usePlaybooks(teamId: string, serviceId: string) {
  return useQuery({
    queryKey: knowledgeKeys.list(teamId, serviceId),
    queryFn: () =>
      unwrap(
        api.GET('/api/v1/teams/{teamId}/playbooks', {
          params: { path: { teamId }, query: serviceId ? { serviceId } : {} },
        }),
      ),
    enabled: teamId !== '',
  })
}

export function usePlaybook(playbookId: string) {
  return useQuery({
    queryKey: knowledgeKeys.playbook(playbookId),
    queryFn: () => unwrap(api.GET('/api/v1/playbooks/{playbookId}', { params: { path: { playbookId } } })),
    enabled: playbookId !== '',
  })
}

function useInvalidatingMutation<TVariables, TResult>(
  mutationFn: (variables: TVariables) => Promise<TResult>,
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: knowledgeKeys.all }),
  })
}

export function useCreatePlaybook() {
  return useInvalidatingMutation(({ teamId, body }: { teamId: string; body: PlaybookRequest }) =>
    unwrap(api.POST('/api/v1/teams/{teamId}/playbooks', { params: { path: { teamId } }, body })),
  )
}

export function useUpdatePlaybook() {
  return useInvalidatingMutation(({ playbookId, body }: { playbookId: string; body: PlaybookRequest }) =>
    unwrap(api.PUT('/api/v1/playbooks/{playbookId}', { params: { path: { playbookId } }, body })),
  )
}

export function useArchivePlaybook() {
  return useInvalidatingMutation((playbookId: string) =>
    unwrap(api.POST('/api/v1/playbooks/{playbookId}/archive', { params: { path: { playbookId } } })),
  )
}

export function useKnowledgeSearch(teamId: string) {
  return useMutation({
    mutationFn: (query: string) =>
      unwrap(
        api.POST('/api/v1/teams/{teamId}/knowledge/search', {
          params: { path: { teamId } },
          body: { query, limit: 8 },
        }),
      ),
  })
}

const ERROR_MESSAGES: Record<string, string> = {
  PLAYBOOK_NOT_FOUND: 'This playbook no longer exists.',
  NOT_A_TEAM_OWNER: 'Only the team owner can manage playbooks.',
  NOT_A_TEAM_MEMBER: 'You are not a member of this team.',
  TEAM_NOT_FOUND: 'That team no longer exists.',
}

/** A user-facing message for a failed knowledge request. */
export function knowledgeErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (error.code === 'INVALID_PLAYBOOK' || error.code === 'INVALID_KNOWLEDGE_QUERY') return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}
