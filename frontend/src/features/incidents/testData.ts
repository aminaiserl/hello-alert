import type { Me } from '@/auth/AuthProvider'
import type { Incident, IncidentDetail, TimelineEntry } from './api'

export const paymentsTeamId = '61000000-0000-0000-0000-000000000001'
export const searchTeamId = '61000000-0000-0000-0000-000000000002'

export const responderMe: Me = {
  id: '00000000-0000-0000-0000-000000000031',
  email: 'rita@example.com',
  fullName: 'Rita Responder',
  isAdmin: false,
  teams: [
    { teamId: paymentsTeamId, teamName: 'Payments', role: 'RESPONDER' },
    { teamId: searchTeamId, teamName: 'Search', role: 'OWNER' },
  ],
}

export function incident(overrides: Partial<Incident> = {}): Incident {
  return {
    id: 'b0000000-0000-0000-0000-000000000001',
    teamId: paymentsTeamId,
    number: 42,
    key: 'INC-42',
    title: 'Checkout outage',
    status: 'OPEN',
    severity: 1,
    severityOverridden: false,
    commanderId: responderMe.id,
    createdBy: responderMe.id,
    openedAt: '2026-12-04T10:05:00Z',
    updatedAt: '2026-12-04T10:05:00Z',
    resolvedAt: null,
    closedAt: null,
    ...overrides,
  }
}

export const checkoutOutage = incident()
export const crawlerIncident = incident({
  id: 'b0000000-0000-0000-0000-000000000002',
  teamId: searchTeamId,
  number: 3,
  key: 'INC-3',
  title: 'Crawler backlog',
  status: 'RESOLVED',
  severity: 3,
})

export const firstAlert = {
  id: 'c0000000-0000-0000-0000-000000000001',
  title: 'Checkout is down',
  serviceId: 'd0000000-0000-0000-0000-000000000001',
  serviceName: 'Checkout API',
  severity: 1,
  status: 'ACKNOWLEDGED' as const,
  createdAt: '2026-12-04T10:00:00Z',
}
export const secondAlert = {
  ...firstAlert,
  id: 'c0000000-0000-0000-0000-000000000002',
  title: 'Payments slow',
  severity: 2,
  status: 'CREATED' as const,
}

export const checkoutDetail: IncidentDetail = {
  incident: checkoutOutage,
  teamName: 'Payments',
  commander: { userId: responderMe.id, fullName: 'Rita Responder' },
  alerts: [firstAlert, secondAlert],
}

const rita = { userId: responderMe.id, fullName: 'Rita Responder' }

export const otto = {
  userId: '00000000-0000-0000-0000-000000000032',
  email: 'otto@example.com',
  fullName: 'Otto Owner',
  role: 'OWNER' as const,
}

export const paymentsTeam = {
  id: paymentsTeamId,
  name: 'Payments',
  description: null,
  createdAt: '2026-11-01T00:00:00Z',
  memberCount: 2,
  members: [otto, { ...rita, email: responderMe.email, role: 'RESPONDER' as const }],
}

export const timeline: TimelineEntry[] = [
  {
    id: 't1',
    sequence: 1,
    type: 'INCIDENT_OPENED',
    actor: rita,
    summary: 'INC-42 opened',
    details: { number: 42 },
    occurredAt: '2026-12-04T10:05:00Z',
  },
  {
    id: 't2',
    sequence: 2,
    type: 'NOTE',
    actor: rita,
    summary: 'Rolled back to v41',
    details: { text: 'Rolled back to v41\nErrors dropping' },
    occurredAt: '2026-12-04T10:10:00Z',
  },
  {
    id: 't3',
    sequence: 3,
    type: 'COPILOT_STEP_RAN',
    actor: null,
    summary: 'Ran: kubectl rollout restart',
    details: {},
    occurredAt: '2026-12-04T10:12:00Z',
  },
]

export const apiError = (status: number, code: string, message = code) => ({
  status,
  body: { code, message, correlationId: 'test' },
})
