import type { Me } from '@/auth/AuthProvider'
import type { Postmortem, PostmortemSection, PostmortemSummary } from './api'

export const paymentsTeamId = '61000000-0000-0000-0000-000000000001'
export const searchTeamId = '61000000-0000-0000-0000-000000000002'
export const incidentId = 'b0000000-0000-0000-0000-000000000001'

export const rita = { userId: '00000000-0000-0000-0000-000000000031', fullName: 'Rita Responder' }
export const olive = { userId: '00000000-0000-0000-0000-000000000032', fullName: 'Olive Owner' }

export const responderMe: Me = {
  id: rita.userId,
  email: 'rita@example.com',
  fullName: rita.fullName,
  isAdmin: false,
  teams: [
    { teamId: paymentsTeamId, teamName: 'Payments', role: 'RESPONDER' },
    { teamId: searchTeamId, teamName: 'Search', role: 'OWNER' },
  ],
}

const at = '2026-12-04T10:30:00Z'

function section(
  key: PostmortemSection['key'],
  title: string,
  content: string,
  source: PostmortemSection['source'] = 'AI',
): PostmortemSection {
  return { key, title, content, items: [], source, updatedAt: at }
}

export function postmortem(overrides: Partial<Postmortem> = {}): Postmortem {
  return {
    id: 'e0000000-0000-0000-0000-000000000001',
    incidentId,
    teamId: paymentsTeamId,
    title: 'INC-42: Checkout outage',
    status: 'DRAFT',
    version: 3,
    sections: [
      section('summary', 'Summary', 'Checkout failed for 20 minutes.'),
      section('customerImpact', 'Customer impact', ''),
      section('detection', 'Detection', 'An alert fired.'),
      section('timeline', 'Timeline', '- 2026-12-04 10:05 UTC — INC-42 opened (Rita Responder)'),
      section('response', 'Response', 'Rolled back.'),
      section('rootCause', 'Root cause', 'Expired certificate', 'HUMAN'),
      section('resolution', 'Resolution', 'Renewed the certificate.'),
      {
        ...section('followUps', 'Follow-ups', ''),
        items: [{ text: 'Automate renewal', ownerId: rita.userId }],
      },
    ],
    approval: {
      nextStep: 'RESPONDER',
      canApprove: true,
      soleApproverReason: null,
      owner: olive,
      eligibleResponders: [rita],
      approvals: [],
    },
    createdAt: at,
    updatedAt: at,
    approvedAt: null,
    generatedAt: at,
    aiUnavailable: false,
    ...overrides,
  }
}

export const draft = postmortem()

export const approved = postmortem({
  status: 'APPROVED',
  approvedAt: '2026-12-04T13:00:00Z',
  approval: {
    nextStep: null,
    canApprove: false,
    soleApproverReason: null,
    owner: olive,
    eligibleResponders: [rita],
    approvals: [
      { ...rita, step: 'RESPONDER', version: 3, approvedAt: '2026-12-04T12:00:00Z' },
      { ...olive, step: 'OWNER', version: 3, approvedAt: '2026-12-04T13:00:00Z' },
    ],
  },
})

export const paymentsMembers = [
  { userId: rita.userId, email: 'rita@example.com', fullName: rita.fullName, role: 'RESPONDER' as const },
  { userId: olive.userId, email: 'olive@example.com', fullName: olive.fullName, role: 'OWNER' as const },
]

export function summary(overrides: Partial<PostmortemSummary> = {}): PostmortemSummary {
  return {
    id: draft.id,
    incidentId,
    teamId: paymentsTeamId,
    title: 'INC-42: Checkout outage',
    status: 'DRAFT',
    version: 3,
    updatedAt: at,
    approvedAt: null,
    ...overrides,
  }
}

export const apiError = (status: number, code: string, message = code) => ({
  status,
  body: { code, message, correlationId: 'test' },
})
