import type { Schemas } from '@/api/client'

export const paymentsTeamId = '10000000-0000-0000-0000-000000000001'
export const searchTeamId = '10000000-0000-0000-0000-000000000002'

export function service(overrides: Partial<Schemas['ServiceResponse']>): Schemas['ServiceResponse'] {
  return {
    id: crypto.randomUUID(),
    name: 'Service',
    description: '',
    teamId: paymentsTeamId,
    teamName: 'Payments',
    runbookUrl: null,
    createdAt: '2026-12-01T09:00:00Z',
    updatedAt: '2026-12-01T09:00:00Z',
    ...overrides,
  }
}

export const checkout = service({
  id: '20000000-0000-0000-0000-000000000001',
  name: 'Checkout API',
  description: 'Takes payments',
  runbookUrl: 'https://runbooks.example/checkout',
})

export const ledger = service({ id: '20000000-0000-0000-0000-000000000002', name: 'Ledger' })

export const crawler = service({
  id: '20000000-0000-0000-0000-000000000003',
  name: 'Crawler',
  teamId: searchTeamId,
  teamName: 'Search',
})

export const allServices = [checkout, crawler, ledger]
