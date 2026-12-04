import type { Me } from '@/auth/AuthProvider'
import type { Schemas } from '@/api/client'

export const paymentsId = '10000000-0000-0000-0000-000000000001'
export const searchId = '10000000-0000-0000-0000-000000000002'
export const oliveId = '00000000-0000-0000-0000-0000000000a1'
export const aliceId = '00000000-0000-0000-0000-0000000000a2'
export const bobId = '00000000-0000-0000-0000-0000000000a3'

export const ownerMe: Me = {
  id: oliveId,
  email: 'olive@example.com',
  fullName: 'Olive Owner',
  isAdmin: false,
  teams: [
    { teamId: paymentsId, teamName: 'Payments', role: 'OWNER' },
    { teamId: searchId, teamName: 'Search', role: 'RESPONDER' },
  ],
}

export const responderMe: Me = {
  ...ownerMe,
  id: aliceId,
  fullName: 'Alice Responder',
  teams: [{ teamId: paymentsId, teamName: 'Payments', role: 'RESPONDER' }],
}

export function shift(overrides: Partial<Schemas['OnCallShift']>): Schemas['OnCallShift'] {
  return {
    userId: aliceId,
    fullName: 'Alice Responder',
    startsAt: '2026-11-30T08:00:00Z',
    endsAt: '2026-12-07T08:00:00Z',
    source: 'ROTATION',
    overrideId: null,
    ...overrides,
  }
}

export const currentShift = shift({})

export const shiftList: Schemas['OnCallShiftList'] = {
  from: '2026-12-04T10:00:00Z',
  to: '2027-01-29T10:00:00Z',
  timezone: 'Europe/Berlin',
  shifts: [
    currentShift,
    shift({
      userId: bobId,
      fullName: 'Bob Responder',
      startsAt: '2026-12-07T08:00:00Z',
      endsAt: '2026-12-14T08:00:00Z',
    }),
  ],
}

export const settings: Schemas['OnCallSettingsResponse'] = {
  timezone: 'Europe/Berlin',
  handoffDay: 'MONDAY',
  handoffTime: '09:00',
  ackTimeoutMinutes: 10,
  configured: true,
}

export const rotation: Schemas['OnCallRotationResponse'] = {
  startDate: '2026-11-30',
  members: [
    { userId: aliceId, fullName: 'Alice Responder', active: true },
    { userId: bobId, fullName: 'Bob Responder', active: true },
  ],
}

export const paymentsTeam: Schemas['TeamDetail'] = {
  id: paymentsId,
  name: 'Payments',
  description: null,
  createdAt: '2026-11-01T10:00:00Z',
  owner: { userId: oliveId, email: 'olive@example.com', fullName: 'Olive Owner', role: 'OWNER' },
  memberCount: 3,
  myRole: 'OWNER',
  members: [
    { userId: aliceId, email: 'alice@example.com', fullName: 'Alice Responder', role: 'RESPONDER' },
    { userId: bobId, email: 'bob@example.com', fullName: 'Bob Responder', role: 'RESPONDER' },
    { userId: oliveId, email: 'olive@example.com', fullName: 'Olive Owner', role: 'OWNER' },
  ],
}

/** The routes the On-call page loads for [teamId], with sensible defaults. */
export function teamRoutes(teamId: string) {
  const base = `/api/v1/teams/${teamId}/oncall`
  return {
    [`GET ${base}/current`]: { body: { at: '2026-12-04T10:00:00Z', shift: currentShift } },
    [`GET ${base}/shifts`]: { body: shiftList },
    [`GET ${base}/settings`]: { body: settings },
    [`GET ${base}/rotation`]: { body: rotation },
    [`GET ${base}/overrides`]: { body: [] },
    [`GET /api/v1/teams/${teamId}`]: { body: paymentsTeam },
  }
}
