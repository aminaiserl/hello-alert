import type { CopilotStep, SuggestionSet } from './api'

export const incidentId = 'b0000000-0000-0000-0000-000000000001'
export const teamId = '61000000-0000-0000-0000-000000000001'
export const playbookId = 'c0000000-0000-0000-0000-000000000001'
export const base = `/api/v1/incidents/${incidentId}/copilot`

const rita = { userId: '00000000-0000-0000-0000-000000000031', fullName: 'Rita Responder' }

export function step(overrides: Partial<CopilotStep> = {}): CopilotStep {
  return {
    id: 'd0000000-0000-0000-0000-000000000001',
    position: 1,
    playbookId,
    playbookTitle: 'Checkout runbook',
    sectionId: 's2',
    sectionHeading: 'Restart the API',
    commandId: 's2.c1',
    language: 'bash',
    command: 'kubectl -n <namespace> rollout restart deploy/api',
    placeholderValues: { deployment: 'api' },
    unfilledPlaceholders: ['namespace'],
    rationale: 'Pods crash-loop after the deploy',
    confidence: 'HIGH',
    expectedOutcome: 'Pods become ready',
    unknowns: ['namespace'],
    outcome: null,
    ...overrides,
  }
}

export function suggestionSet(overrides: Partial<SuggestionSet> = {}): SuggestionSet {
  return {
    id: 'e0000000-0000-0000-0000-000000000001',
    incidentId,
    mode: 'AI',
    fallbackReason: null,
    notice: null,
    modelId: 'openai:gpt-5-mini',
    createdBy: rita,
    createdAt: '2026-12-05T09:00:00Z',
    steps: [
      step(),
      step({
        id: 'd0000000-0000-0000-0000-000000000002',
        position: 2,
        sectionId: 's4',
        sectionHeading: 'Escalate',
        commandId: null,
        language: null,
        command: null,
        placeholderValues: {},
        unfilledPlaceholders: [],
        confidence: 'LOW',
        rationale: 'If the restart does not help',
        expectedOutcome: null,
        unknowns: [],
      }),
    ],
    ...overrides,
  }
}

export const fallbackSet = suggestionSet({
  id: 'e0000000-0000-0000-0000-000000000002',
  mode: 'FALLBACK',
  fallbackReason: 'LLM_UNAVAILABLE',
  notice:
    'The AI model is unavailable, so these are the best-matching playbook sections, not AI-ranked steps.',
  modelId: null,
  steps: [
    step({ confidence: 'LOW', rationale: 'Matched the incident by search; not ranked by the AI model.' }),
  ],
})

export const olderSet = suggestionSet({
  id: 'e0000000-0000-0000-0000-000000000003',
  createdAt: '2026-12-05T08:00:00Z',
  steps: [
    step({
      id: 'd0000000-0000-0000-0000-000000000009',
      sectionHeading: 'Check the database',
      outcome: {
        outcome: 'FAILED',
        note: 'No RBAC',
        output: 'Error from server (Forbidden)',
        recordedBy: rita,
        recordedAt: '2026-12-05T08:10:00Z',
      },
    }),
  ],
})
