import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, unwrap, type Schemas } from '@/api/client'

export type Service = Schemas['ServiceResponse']

export interface ServiceFilters {
  teamId?: string
  query?: string
}

export const serviceKeys = {
  all: ['servicecatalog'] as const,
  list: (filters: ServiceFilters) => ['servicecatalog', 'list', filters] as const,
  teams: ['servicecatalog', 'teams'] as const,
}

/** Every team (for the administrator; other users get only their own teams). */
export function useTeams(enabled: boolean) {
  return useQuery({
    queryKey: serviceKeys.teams,
    queryFn: () => unwrap(api.GET('/api/v1/teams')),
    enabled,
  })
}

/** Active services ordered by name; filters are applied by the backend. */
export function useServices(filters: ServiceFilters = {}) {
  const normalized: ServiceFilters = {
    ...(filters.teamId ? { teamId: filters.teamId } : {}),
    ...(filters.query?.trim() ? { query: filters.query.trim() } : {}),
  }
  return useQuery({
    queryKey: serviceKeys.list(normalized),
    queryFn: () => unwrap(api.GET('/api/v1/services', { params: { query: normalized } })),
    placeholderData: keepPreviousData,
  })
}

function useInvalidatingMutation<TVariables, TResult>(
  mutationFn: (variables: TVariables) => Promise<TResult>,
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serviceKeys.all }),
  })
}

export function useCreateService() {
  return useInvalidatingMutation(
    ({ teamId, body }: { teamId: string; body: Schemas['CreateServiceRequest'] }) =>
      unwrap(api.POST('/api/v1/teams/{teamId}/services', { params: { path: { teamId } }, body })),
  )
}

export function useUpdateService() {
  return useInvalidatingMutation(
    ({ serviceId, body }: { serviceId: string; body: Schemas['UpdateServiceRequest'] }) =>
      unwrap(api.PATCH('/api/v1/services/{serviceId}', { params: { path: { serviceId } }, body })),
  )
}

export function useArchiveService() {
  return useInvalidatingMutation((serviceId: string) =>
    unwrap(api.POST('/api/v1/services/{serviceId}/archive', { params: { path: { serviceId } } })),
  )
}

export function useReassignService() {
  return useInvalidatingMutation(({ serviceId, teamId }: { serviceId: string; teamId: string }) =>
    unwrap(
      api.POST('/api/v1/services/{serviceId}/reassign', {
        params: { path: { serviceId } },
        body: { teamId },
      }),
    ),
  )
}

const ERROR_MESSAGES: Record<string, string> = {
  SERVICE_NAME_TAKEN: 'A service with this name already exists.',
  SERVICE_NOT_FOUND: 'This service no longer exists.',
  NOT_A_TEAM_OWNER: 'Only the team owner can manage this service.',
  ADMIN_REQUIRED: 'Only the administrator can reassign services.',
  TEAM_NOT_FOUND: 'That team no longer exists.',
}

/** A user-facing message for a failed service request. */
export function serviceErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (error.code === 'INVALID_SERVICE') return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}
