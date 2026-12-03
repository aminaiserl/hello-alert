import type { Me } from '@/auth/AuthProvider'
import type { TeamDetail, TeamSummary, User } from './api'

export const ownerMe: Me = {
  id: 'u-owner',
  email: 'olive@example.com',
  fullName: 'Olive Owner',
  isAdmin: false,
  teams: [{ teamId: 't-pay', teamName: 'Payments', role: 'OWNER' }],
}

export const responderMe: Me = {
  id: 'u-resp',
  email: 'rae@example.com',
  fullName: 'Rae Responder',
  isAdmin: false,
  teams: [{ teamId: 't-pay', teamName: 'Payments', role: 'RESPONDER' }],
}

export const paymentsSummary: TeamSummary = {
  id: 't-pay',
  name: 'Payments',
  description: 'Money flows',
  createdAt: '2026-12-01T10:00:00Z',
  owner: { userId: 'u-owner', email: 'olive@example.com', fullName: 'Olive Owner', role: 'OWNER' },
  memberCount: 2,
  myRole: 'OWNER',
}

export const searchSummary: TeamSummary = {
  id: 't-search',
  name: 'Search',
  description: null,
  createdAt: '2026-12-02T10:00:00Z',
  owner: { userId: 'u-sam', email: 'sam@example.com', fullName: 'Sam Search', role: 'OWNER' },
  memberCount: 1,
  myRole: null,
}

export const paymentsDetail: TeamDetail = {
  ...paymentsSummary,
  members: [
    { userId: 'u-owner', email: 'olive@example.com', fullName: 'Olive Owner', role: 'OWNER' },
    { userId: 'u-resp', email: 'rae@example.com', fullName: 'Rae Responder', role: 'RESPONDER' },
  ],
}

export const users: User[] = [
  {
    id: 'u-kim',
    email: 'kim@example.com',
    fullName: 'Kim Lee',
    isAdmin: false,
    createdAt: '2026-12-01T10:00:00Z',
  },
  {
    id: 'u-max',
    email: 'max@example.com',
    fullName: 'Max Mustermann',
    isAdmin: false,
    createdAt: '2026-12-01T11:00:00Z',
  },
]

export const userPage = (items: User[] = users) => ({ items, page: 0, size: 20, total: items.length })

export const apiError = (status: number, code: string, message: string) => ({
  status,
  body: { code, message, correlationId: 'test' },
})
