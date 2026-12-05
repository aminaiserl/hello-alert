import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, unwrap, type Schemas } from '@/api/client'

export type SuggestionSet = Schemas['CopilotSuggestionSet']
export type CopilotStep = Schemas['CopilotStep']
export type StepOutcome = Schemas['CopilotStepOutcome']
export type Confidence = Schemas['CopilotConfidence']

export const copilotKeys = {
  all: ['copilot'] as const,
  history: (incidentId: string) => ['copilot', 'history', incidentId] as const,
}

/** The incidents feature's timeline query key (`incidentKeys.timeline` in features/incidents/api.ts). */
const incidentTimelineKey = (incidentId: string) => ['incidents', 'timeline', incidentId] as const

/** Pasted output is limited to 20 KB (UTF-8) by the backend. */
export const MAX_OUTPUT_BYTES = 20 * 1024
export const MAX_NOTE_LENGTH = 2000

export function useSuggestionHistory(incidentId: string) {
  return useQuery({
    queryKey: copilotKeys.history(incidentId),
    queryFn: () =>
      unwrap(
        api.GET('/api/v1/incidents/{incidentId}/copilot/suggestions', {
          params: { path: { incidentId } },
        }),
      ),
  })
}

export function useSuggestSteps(incidentId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () =>
      unwrap(
        api.POST('/api/v1/incidents/{incidentId}/copilot/suggestions', {
          params: { path: { incidentId } },
        }),
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: copilotKeys.history(incidentId) })
    },
  })
}

export interface OutcomeInput {
  stepId: string
  outcome: StepOutcome
  output?: string
  note?: string
}

/** Records a step outcome; the backend appends it to the incident timeline, so that query refreshes too. */
export function useRecordOutcome(incidentId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ stepId, ...body }: OutcomeInput) =>
      unwrap(
        api.POST('/api/v1/incidents/{incidentId}/copilot/steps/{stepId}/outcome', {
          params: { path: { incidentId, stepId } },
          body,
        }),
      ),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: copilotKeys.history(incidentId) }),
        queryClient.invalidateQueries({ queryKey: incidentTimelineKey(incidentId) }),
      ])
    },
  })
}

const ERROR_MESSAGES: Record<string, string> = {
  INCIDENT_CLOSED: 'The incident is closed, so the copilot is read-only.',
  INCIDENT_NOT_FOUND: 'This incident no longer exists.',
  COPILOT_STEP_NOT_FOUND: 'This step no longer exists. Reload and try again.',
  STEP_OUTCOME_ALREADY_RECORDED: 'Someone already recorded an outcome for this step.',
  NOT_A_TEAM_MEMBER: "Only members of the incident's team can use the copilot.",
}

/** A user-facing message for a failed copilot request. */
export function copilotErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (error.code === 'INVALID_STEP_OUTCOME') return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}

export const CONFIDENCE_LABELS: Record<Confidence, string> = {
  LOW: 'Low confidence',
  MEDIUM: 'Medium confidence',
  HIGH: 'High confidence',
}

export const OUTCOME_LABELS: Record<StepOutcome, string> = {
  RAN: 'Ran',
  FAILED: 'Failed',
  SKIPPED: 'Skipped',
}

const PLACEHOLDER =
  /<([A-Za-z_][A-Za-z0-9_.-]*)>|\{\{\s*([A-Za-z_][A-Za-z0-9_.-]*)\s*\}\}|\$\{([A-Za-z_][A-Za-z0-9_]*)\}/g

export type CommandPart = { text: string; placeholder?: string }

/** Splits a rendered command into plain text and the placeholders that are still unfilled. */
export function commandParts(command: string, unfilled: string[]): CommandPart[] {
  const parts: CommandPart[] = []
  let last = 0
  for (const match of command.matchAll(PLACEHOLDER)) {
    const name = match[1] ?? match[2] ?? match[3] ?? ''
    if (!unfilled.includes(name)) continue
    if (match.index > last) parts.push({ text: command.slice(last, match.index) })
    parts.push({ text: match[0], placeholder: name })
    last = match.index + match[0].length
  }
  if (last < command.length) parts.push({ text: command.slice(last) })
  return parts
}
