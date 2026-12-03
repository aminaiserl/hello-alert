import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiRequestError, api, unwrap, type Schemas } from '@/api/client'
import { meQueryKey } from '@/auth/AuthProvider'

export type TeamSummary = Schemas['TeamSummary']
export type TeamDetail = Schemas['TeamDetail']
export type TeamMember = Schemas['TeamMember']
export type User = Schemas['User']
export type CreateTeamRequest = Schemas['CreateTeamRequest']
export type CreateUserRequest = Schemas['CreateUserRequest']

export const identityKeys = {
  teams: ['identity', 'teams'] as const,
  team: (teamId: string) => ['identity', 'teams', teamId] as const,
  users: (query: string, page: number) => ['identity', 'users', { query, page }] as const,
  allUsers: ['identity', 'users'] as const,
}

export const USERS_PAGE_SIZE = 20

/** Client errors (403, 404, …) will not change on retry; only retry server and network failures once. */
const retryServerErrors = (failureCount: number, error: unknown) =>
  !(error instanceof ApiRequestError && error.status < 500) && failureCount < 1

export function useTeams() {
  return useQuery({
    queryKey: identityKeys.teams,
    queryFn: () => unwrap(api.GET('/api/v1/teams')),
    retry: retryServerErrors,
  })
}

export function useTeam(teamId: string) {
  return useQuery({
    queryKey: identityKeys.team(teamId),
    queryFn: () => unwrap(api.GET('/api/v1/teams/{teamId}', { params: { path: { teamId } } })),
    retry: retryServerErrors,
  })
}

export function useUsers(query: string, page = 0, { enabled = true } = {}) {
  return useQuery({
    queryKey: identityKeys.users(query, page),
    queryFn: () =>
      unwrap(
        api.GET('/api/v1/users', {
          params: { query: { query: query || undefined, page, size: USERS_PAGE_SIZE } },
        }),
      ),
    placeholderData: keepPreviousData,
    retry: retryServerErrors,
    enabled,
  })
}

/** Team and membership changes affect the team list, team detail and the signed-in user's own teams. */
function useInvalidateTeams() {
  const queryClient = useQueryClient()
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: identityKeys.teams }),
      queryClient.invalidateQueries({ queryKey: meQueryKey }),
    ])
}

export function useCreateTeam() {
  const invalidate = useInvalidateTeams()
  return useMutation({
    mutationFn: (body: CreateTeamRequest) => unwrap(api.POST('/api/v1/teams', { body })),
    onSuccess: invalidate,
  })
}

export function useAddMember(teamId: string) {
  const invalidate = useInvalidateTeams()
  return useMutation({
    mutationFn: (email: string) =>
      unwrap(api.POST('/api/v1/teams/{teamId}/members', { params: { path: { teamId } }, body: { email } })),
    onSuccess: invalidate,
  })
}

export function useRemoveMember(teamId: string) {
  const invalidate = useInvalidateTeams()
  return useMutation({
    mutationFn: (userId: string) =>
      unwrap(api.DELETE('/api/v1/teams/{teamId}/members/{userId}', { params: { path: { teamId, userId } } })),
    onSuccess: invalidate,
  })
}

export function useTransferOwnership(teamId: string) {
  const invalidate = useInvalidateTeams()
  return useMutation({
    mutationFn: (userId: string) =>
      unwrap(
        api.POST('/api/v1/teams/{teamId}/ownership', { params: { path: { teamId } }, body: { userId } }),
      ),
    onSuccess: invalidate,
  })
}

export function useCreateUser() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CreateUserRequest) => unwrap(api.POST('/api/v1/users', { body })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: identityKeys.allUsers }),
  })
}

export function useResetPassword() {
  return useMutation({
    mutationFn: ({ userId, password }: { userId: string; password: string }) =>
      unwrap(
        api.PUT('/api/v1/users/{userId}/password', { params: { path: { userId } }, body: { password } }),
      ),
  })
}

export function useDeactivateUser() {
  const queryClient = useQueryClient()
  const invalidateTeams = useInvalidateTeams()
  return useMutation({
    mutationFn: (userId: string) =>
      unwrap(api.DELETE('/api/v1/users/{userId}', { params: { path: { userId } } })),
    onSuccess: () =>
      Promise.all([queryClient.invalidateQueries({ queryKey: identityKeys.allUsers }), invalidateTeams()]),
  })
}

/** A readable message for a failed request (the backend's message, or a generic fallback). */
export function errorMessage(error: unknown): string {
  return error instanceof Error && error.message ? error.message : 'Something went wrong'
}
