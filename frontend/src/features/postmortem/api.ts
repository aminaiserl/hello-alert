import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, credentialStore, unwrap, type Schemas } from '@/api/client'

export type Postmortem = Schemas['Postmortem']
export type PostmortemSection = Schemas['PostmortemSection']
export type PostmortemSectionKey = Schemas['PostmortemSectionKey']
export type PostmortemStatus = Schemas['PostmortemStatus']
export type PostmortemSummary = Schemas['PostmortemSummary']
export type FollowUpItem = Schemas['FollowUpItem']

/** How often an open draft is refetched, so background regeneration shows up. */
export const POSTMORTEM_POLL_MS = 10_000

export const postmortemKeys = {
  all: ['postmortem'] as const,
  list: (status: PostmortemStatus | '') => ['postmortem', 'list', status] as const,
  draft: (incidentId: string) => ['postmortem', 'draft', incidentId] as const,
  members: (teamId: string) => ['postmortem', 'members', teamId] as const,
}

export const POSTMORTEM_STATUS_LABELS: Record<PostmortemStatus, string> = {
  DRAFT: 'Draft',
  APPROVED: 'Approved',
}

export function usePostmortems(status: PostmortemStatus | '') {
  return useQuery({
    queryKey: postmortemKeys.list(status),
    queryFn: () => unwrap(api.GET('/api/v1/postmortems', { params: { query: status ? { status } : {} } })),
  })
}

export function usePostmortem(incidentId: string) {
  return useQuery({
    queryKey: postmortemKeys.draft(incidentId),
    queryFn: () =>
      unwrap(api.GET('/api/v1/incidents/{incidentId}/postmortem', { params: { path: { incidentId } } })),
    refetchInterval: (query) => (query.state.data?.status === 'APPROVED' ? false : POSTMORTEM_POLL_MS),
    retry: false,
  })
}

/** Team members, to pick follow-up owners. */
export function useTeamMembers(teamId: string, enabled: boolean) {
  return useQuery({
    queryKey: postmortemKeys.members(teamId),
    queryFn: async () =>
      (await unwrap(api.GET('/api/v1/teams/{teamId}', { params: { path: { teamId } } }))).members,
    enabled,
  })
}

function usePostmortemMutation<TVariables>(
  incidentId: string,
  mutationFn: (variables: TVariables) => Promise<Postmortem>,
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: async (postmortem) => {
      queryClient.setQueryData(postmortemKeys.draft(incidentId), postmortem)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['postmortem', 'list'] }),
        queryClient.invalidateQueries({ queryKey: ['incidents', 'timeline', incidentId] }),
      ])
    },
  })
}

export interface SectionEdit {
  key: PostmortemSectionKey
  version: number
  content?: string
  items?: FollowUpItem[]
}

export function useEditSection(incidentId: string) {
  return usePostmortemMutation(incidentId, ({ key, ...body }: SectionEdit) =>
    unwrap(
      api.PUT('/api/v1/incidents/{incidentId}/postmortem/sections/{section}', {
        params: { path: { incidentId, section: key } },
        body,
      }),
    ),
  )
}

export function useApprove(incidentId: string) {
  return usePostmortemMutation(incidentId, (version: number) =>
    unwrap(
      api.POST('/api/v1/incidents/{incidentId}/postmortem/approvals', {
        params: { path: { incidentId } },
        body: { version },
      }),
    ),
  )
}

/** Downloads the Markdown export (the API needs the Basic credentials, so a plain link would not do). */
export async function downloadMarkdown(incidentId: string, fileName: string) {
  const token = credentialStore.get()
  const response = await fetch(new URL(`/api/v1/incidents/${incidentId}/postmortem.md`, location.origin), {
    headers: token ? { Authorization: `Basic ${token}` } : {},
  })
  if (!response.ok) throw new ApiRequestError(response.status, `HTTP_${response.status}`, 'Export failed')
  const markdown = await response.text()
  if (typeof URL.createObjectURL !== 'function') return markdown
  const url = URL.createObjectURL(new Blob([markdown], { type: 'text/markdown' }))
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  URL.revokeObjectURL(url)
  return markdown
}

export const VERSION_CONFLICT = 'POSTMORTEM_VERSION_CONFLICT'

const ERROR_MESSAGES: Record<string, string> = {
  [VERSION_CONFLICT]: 'Someone changed this postmortem in the meantime.',
  POSTMORTEM_LOCKED: 'The postmortem is approved and can no longer be edited.',
  POSTMORTEM_ALREADY_APPROVED: 'The postmortem is already approved.',
  DUPLICATE_APPROVER: 'You already approved this postmortem. A different person must approve next.',
  RESPONDER_APPROVAL_REQUIRED: 'An incident responder must approve before the team owner.',
  NOT_AN_INCIDENT_RESPONDER:
    'Only an incident responder (a team member who worked on the incident) can approve first.',
  OWNER_APPROVAL_REQUIRED: 'Only the team owner can give this approval.',
  NOT_A_TEAM_MEMBER: "Only members of the incident's team can do this.",
}

/** A user-facing message for a failed postmortem request. */
export function postmortemErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (error.code === 'INVALID_POSTMORTEM_EDIT') return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}

export function isVersionConflict(error: unknown): boolean {
  return error instanceof ApiRequestError && error.code === VERSION_CONFLICT
}
