import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, unwrap, type Schemas } from '@/api/client'

export type Incident = Schemas['Incident']
export type IncidentDetail = Schemas['IncidentDetail']
export type IncidentStatus = Schemas['IncidentStatus']
export type TimelineEntry = Schemas['TimelineEntry']

export interface IncidentFilters {
  teamId: string
  status: IncidentStatus | ''
}

export const incidentKeys = {
  all: ['incidents'] as const,
  list: (filters: IncidentFilters) => ['incidents', 'list', filters] as const,
  forAlert: (alertId: string) => ['incidents', 'forAlert', alertId] as const,
  detail: (incidentId: string) => ['incidents', 'detail', incidentId] as const,
  timeline: (incidentId: string) => ['incidents', 'timeline', incidentId] as const,
  members: (teamId: string) => ['incidents', 'members', teamId] as const,
}

export const INCIDENT_STATUS_LABELS: Record<IncidentStatus, string> = {
  OPEN: 'Open',
  INVESTIGATING: 'Investigating',
  RESOLVED: 'Resolved',
  CLOSED: 'Closed',
}

/** The transitions the backend allows from each status, with the button label. */
export const NEXT_STATUSES: Record<IncidentStatus, { status: IncidentStatus; label: string }[]> = {
  OPEN: [{ status: 'INVESTIGATING', label: 'Start investigating' }],
  INVESTIGATING: [{ status: 'RESOLVED', label: 'Resolve' }],
  RESOLVED: [
    { status: 'CLOSED', label: 'Close' },
    { status: 'INVESTIGATING', label: 'Reopen' },
  ],
  CLOSED: [],
}

export function useIncidents(filters: IncidentFilters) {
  return useQuery({
    queryKey: incidentKeys.list(filters),
    queryFn: () =>
      unwrap(
        api.GET('/api/v1/incidents', {
          params: {
            query: {
              ...(filters.teamId ? { teamId: filters.teamId } : {}),
              ...(filters.status ? { status: filters.status } : {}),
            },
          },
        }),
      ),
  })
}

/** Open incidents of a team (to link an alert to). */
export function useTeamIncidents(teamId: string, enabled: boolean) {
  return useQuery({
    queryKey: incidentKeys.list({ teamId, status: '' }),
    queryFn: () => unwrap(api.GET('/api/v1/incidents', { params: { query: { teamId } } })),
    enabled,
  })
}

/** The incident an alert is linked to, if any. */
export function useIncidentOfAlert(alertId: string) {
  return useQuery({
    queryKey: incidentKeys.forAlert(alertId),
    queryFn: async () => {
      const incidents = await unwrap(api.GET('/api/v1/incidents', { params: { query: { alertId } } }))
      return incidents[0] ?? null
    },
  })
}

export function useIncident(incidentId: string) {
  return useQuery({
    queryKey: incidentKeys.detail(incidentId),
    queryFn: () => unwrap(api.GET('/api/v1/incidents/{incidentId}', { params: { path: { incidentId } } })),
  })
}

export function useTimeline(incidentId: string) {
  return useQuery({
    queryKey: incidentKeys.timeline(incidentId),
    queryFn: () =>
      unwrap(api.GET('/api/v1/incidents/{incidentId}/timeline', { params: { path: { incidentId } } })),
  })
}

/** Members of the incident's team, to pick a commander from. */
export function useTeamMembers(teamId: string, enabled: boolean) {
  return useQuery({
    queryKey: incidentKeys.members(teamId),
    queryFn: async () =>
      (await unwrap(api.GET('/api/v1/teams/{teamId}', { params: { path: { teamId } } }))).members,
    enabled,
  })
}

/** Incident changes also change alerts (closing, linking), so both caches are refreshed. */
function useIncidentMutation<TVariables, TResult>(mutationFn: (variables: TVariables) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: incidentKeys.all }),
        queryClient.invalidateQueries({ queryKey: ['alerts'] }),
      ])
    },
  })
}

export function useCreateIncident() {
  return useIncidentMutation((body: Schemas['CreateIncidentRequest']) =>
    unwrap(api.POST('/api/v1/incidents', { body })),
  )
}

export function useLinkAlert() {
  return useIncidentMutation(({ incidentId, alertId }: { incidentId: string; alertId: string }) =>
    unwrap(
      api.POST('/api/v1/incidents/{incidentId}/alerts', {
        params: { path: { incidentId } },
        body: { alertId },
      }),
    ),
  )
}

export function useUnlinkAlert() {
  return useIncidentMutation(({ incidentId, alertId }: { incidentId: string; alertId: string }) =>
    unwrap(
      api.DELETE('/api/v1/incidents/{incidentId}/alerts/{alertId}', {
        params: { path: { incidentId, alertId } },
      }),
    ),
  )
}

export function useChangeIncidentStatus() {
  return useIncidentMutation(({ incidentId, status }: { incidentId: string; status: IncidentStatus }) =>
    unwrap(
      api.POST('/api/v1/incidents/{incidentId}/status', {
        params: { path: { incidentId } },
        body: { status },
      }),
    ),
  )
}

export function useChangeIncidentSeverity() {
  return useIncidentMutation(
    ({ incidentId, severity, reason }: { incidentId: string; severity: number; reason: string }) =>
      unwrap(
        api.POST('/api/v1/incidents/{incidentId}/severity', {
          params: { path: { incidentId } },
          body: { severity, reason },
        }),
      ),
  )
}

export function useAssignCommander() {
  return useIncidentMutation(({ incidentId, userId }: { incidentId: string; userId: string }) =>
    unwrap(
      api.PUT('/api/v1/incidents/{incidentId}/commander', {
        params: { path: { incidentId } },
        body: { userId },
      }),
    ),
  )
}

export function useAddNote() {
  return useIncidentMutation(({ incidentId, text }: { incidentId: string; text: string }) =>
    unwrap(
      api.POST('/api/v1/incidents/{incidentId}/notes', { params: { path: { incidentId } }, body: { text } }),
    ),
  )
}

const ERROR_MESSAGES: Record<string, string> = {
  INCIDENT_NOT_FOUND: 'This incident no longer exists.',
  ILLEGAL_INCIDENT_TRANSITION: 'The incident changed in the meantime. Reload and try again.',
  INCIDENT_CLOSED: 'The incident is closed.',
  INCIDENT_CHANGED: 'The incident changed in the meantime. Reload and try again.',
  ALERT_ALREADY_LINKED: 'The alert is already linked to an incident.',
  LAST_LINKED_ALERT: 'An incident keeps at least one alert.',
  ALERT_NOT_LINKED: 'The alert is not linked to this incident.',
  NOT_A_TEAM_MEMBER: "Only members of the incident's team can do this.",
}

/** A user-facing message for a failed incidents request. */
export function incidentErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (
      ['INVALID_INCIDENT', 'INVALID_NOTE', 'INVALID_SEVERITY_CHANGE', 'INVALID_COMMANDER'].includes(
        error.code,
      )
    )
      return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}
