import type { Me } from '@/auth/AuthProvider'
import type { Service } from '@/features/servicecatalog'
import type { Alert, AlertDetail, Notification } from './api'

export const paymentsTeamId = '60000000-0000-0000-0000-000000000001'
export const searchTeamId = '60000000-0000-0000-0000-000000000002'

export const responderMe: Me = {
  id: '00000000-0000-0000-0000-000000000021',
  email: 'rita@example.com',
  fullName: 'Rita Responder',
  isAdmin: false,
  teams: [{ teamId: paymentsTeamId, teamName: 'Payments', role: 'RESPONDER' }],
}

export const outsiderMe: Me = { ...responderMe, id: '00000000-0000-0000-0000-000000000022', teams: [] }

export const checkoutService: Service = {
  id: '70000000-0000-0000-0000-000000000001',
  name: 'Checkout API',
  description: '',
  teamId: paymentsTeamId,
  teamName: 'Payments',
  runbookUrl: null,
  createdAt: '2026-12-01T09:00:00Z',
  updatedAt: '2026-12-01T09:00:00Z',
}

export function alert(overrides: Partial<Alert> = {}): Alert {
  return {
    id: '80000000-0000-0000-0000-000000000001',
    teamId: paymentsTeamId,
    teamName: 'Payments',
    serviceId: checkoutService.id,
    serviceName: 'Checkout API',
    title: 'Checkout is down',
    description: '502 on every request',
    severity: 1,
    status: 'CREATED',
    routingState: 'ROUTED',
    reporterId: outsiderMe.id,
    createdAt: '2026-12-04T10:00:00Z',
    updatedAt: '2026-12-04T10:00:00Z',
    acknowledgedAt: null,
    acknowledgedBy: null,
    resolvedAt: null,
    resolvedBy: null,
    closedAt: null,
    closedBy: null,
    ...overrides,
  }
}

export const checkoutDown = alert()
export const ledgerSlow = alert({
  id: '80000000-0000-0000-0000-000000000002',
  title: 'Ledger slow',
  severity: 3,
  status: 'ACKNOWLEDGED',
  routingState: 'NEEDS_ATTENTION',
})
export const crawlerStuck = alert({
  id: '80000000-0000-0000-0000-000000000003',
  title: 'Crawler stuck',
  teamId: searchTeamId,
  teamName: 'Search',
  serviceName: 'Crawler',
  severity: 2,
})

const rita = { userId: responderMe.id, fullName: 'Rita Responder' }
const paul = { userId: outsiderMe.id, fullName: 'Paul Reporter' }

export const checkoutDetail: AlertDetail = {
  alert: checkoutDown,
  reporter: paul,
  nextEscalationAt: '2026-12-04T10:10:00Z',
  history: [
    {
      id: 'e1',
      type: 'CREATED',
      actor: paul,
      occurredAt: '2026-12-04T10:00:00Z',
      step: null,
      recipients: [],
      fromSeverity: null,
      toSeverity: null,
      note: null,
    },
    {
      id: 'e2',
      type: 'NOTIFIED',
      actor: null,
      occurredAt: '2026-12-04T10:00:00Z',
      step: 'RESPONDER',
      recipients: [rita],
      fromSeverity: null,
      toSeverity: null,
      note: null,
    },
    {
      id: 'e3',
      type: 'SEVERITY_CHANGED',
      actor: rita,
      occurredAt: '2026-12-04T10:02:00Z',
      step: null,
      recipients: [],
      fromSeverity: 2,
      toSeverity: 1,
      note: 'Card payments fail too',
    },
  ],
}

export function notification(overrides: Partial<Notification> = {}): Notification {
  return {
    id: '90000000-0000-0000-0000-000000000001',
    type: 'ALERT_ASSIGNED',
    title: 'SEV1 Checkout API: Checkout is down',
    alertId: checkoutDown.id,
    incidentId: null,
    createdAt: '2026-12-04T10:00:00Z',
    readAt: null,
    ...overrides,
  }
}

export const apiError = (status: number, code: string, message = code) => ({
  status,
  body: { code, message, correlationId: 'test' },
})
