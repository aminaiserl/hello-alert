import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, unwrap, type Schemas } from '@/api/client'

export type OnCallShift = Schemas['OnCallShift']
export type OnCallSettings = Schemas['OnCallSettingsResponse']
export type OnCallRotation = Schemas['OnCallRotationResponse']
export type OnCallOverride = Schemas['OnCallOverrideResponse']
export type DayOfWeek = Schemas['OnCallDayOfWeek']

export const oncallKeys = {
  all: ['oncall'] as const,
  team: (teamId: string) => ['oncall', teamId] as const,
  current: (teamId: string) => ['oncall', teamId, 'current'] as const,
  shifts: (teamId: string) => ['oncall', teamId, 'shifts'] as const,
  settings: (teamId: string) => ['oncall', teamId, 'settings'] as const,
  rotation: (teamId: string) => ['oncall', teamId, 'rotation'] as const,
  overrides: (teamId: string) => ['oncall', teamId, 'overrides'] as const,
  members: (teamId: string) => ['oncall', teamId, 'members'] as const,
  teams: ['oncall', 'teams'] as const,
}

const path = (teamId: string) => ({ params: { path: { teamId } } })

export function useCurrentOnCall(teamId: string) {
  return useQuery({
    queryKey: oncallKeys.current(teamId),
    queryFn: () => unwrap(api.GET('/api/v1/teams/{teamId}/oncall/current', path(teamId))),
    // Keep "on call now" fresh while the page is open.
    refetchInterval: 60_000,
  })
}

/** Shifts for the next 8 weeks (the backend default range). */
export function useUpcomingShifts(teamId: string) {
  return useQuery({
    queryKey: oncallKeys.shifts(teamId),
    queryFn: () => unwrap(api.GET('/api/v1/teams/{teamId}/oncall/shifts', path(teamId))),
  })
}

export function useOnCallSettings(teamId: string) {
  return useQuery({
    queryKey: oncallKeys.settings(teamId),
    queryFn: () => unwrap(api.GET('/api/v1/teams/{teamId}/oncall/settings', path(teamId))),
  })
}

export function useRotation(teamId: string) {
  return useQuery({
    queryKey: oncallKeys.rotation(teamId),
    queryFn: () => unwrap(api.GET('/api/v1/teams/{teamId}/oncall/rotation', path(teamId))),
  })
}

export function useOverrides(teamId: string) {
  return useQuery({
    queryKey: oncallKeys.overrides(teamId),
    queryFn: () => unwrap(api.GET('/api/v1/teams/{teamId}/oncall/overrides', path(teamId))),
  })
}

/** The team's current members (for the rotation and override editors). */
export function useTeamMembers(teamId: string, { enabled = true } = {}) {
  return useQuery({
    queryKey: oncallKeys.members(teamId),
    queryFn: async () => (await unwrap(api.GET('/api/v1/teams/{teamId}', path(teamId)))).members,
    enabled,
  })
}

/** Every team, for the administrator (who is usually not a member). */
export function useAllTeams({ enabled }: { enabled: boolean }) {
  return useQuery({
    queryKey: oncallKeys.teams,
    queryFn: () => unwrap(api.GET('/api/v1/teams')),
    enabled,
  })
}

function useTeamMutation<TVariables, TResult>(
  teamId: string,
  mutationFn: (variables: TVariables) => Promise<TResult>,
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: oncallKeys.team(teamId) }),
  })
}

export function useUpdateSettings(teamId: string) {
  return useTeamMutation(teamId, (body: Schemas['UpdateOnCallSettingsRequest']) =>
    unwrap(api.PUT('/api/v1/teams/{teamId}/oncall/settings', { ...path(teamId), body })),
  )
}

export function useUpdateRotation(teamId: string) {
  return useTeamMutation(teamId, (body: Schemas['UpdateOnCallRotationRequest']) =>
    unwrap(api.PUT('/api/v1/teams/{teamId}/oncall/rotation', { ...path(teamId), body })),
  )
}

export function useCreateOverride(teamId: string) {
  return useTeamMutation(teamId, (body: Schemas['CreateOnCallOverrideRequest']) =>
    unwrap(api.POST('/api/v1/teams/{teamId}/oncall/overrides', { ...path(teamId), body })),
  )
}

export function useDeleteOverride(teamId: string) {
  return useTeamMutation(teamId, (overrideId: string) =>
    unwrap(
      api.DELETE('/api/v1/teams/{teamId}/oncall/overrides/{overrideId}', {
        params: { path: { teamId, overrideId } },
      }),
    ),
  )
}

const ERROR_MESSAGES: Record<string, string> = {
  NOT_A_TEAM_OWNER: 'Only the team owner can change the on-call schedule.',
  NOT_A_TEAM_MEMBER: 'You are not a member of this team.',
  TEAM_NOT_FOUND: 'That team no longer exists.',
  ONCALL_OVERRIDE_NOT_FOUND: 'This override no longer exists.',
  MALFORMED_REQUEST: 'Please check the values you entered.',
}

const VALIDATION_CODES = new Set(['INVALID_ONCALL_SETTINGS', 'INVALID_ROTATION', 'INVALID_OVERRIDE'])

/** A user-facing message for a failed on-call request. */
export function oncallErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (VALIDATION_CODES.has(error.code)) return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}
