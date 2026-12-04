import type { Me } from '@/auth/AuthProvider'
import type { Service } from '@/features/servicecatalog'
import type { KnowledgeHit, Playbook, PlaybookSummary } from './api'

export const paymentsTeamId = '30000000-0000-0000-0000-000000000001'
export const searchTeamId = '30000000-0000-0000-0000-000000000002'

export const ownerMe: Me = {
  id: '00000000-0000-0000-0000-000000000011',
  email: 'olive@example.com',
  fullName: 'Olive Owner',
  isAdmin: false,
  teams: [
    { teamId: paymentsTeamId, teamName: 'Payments', role: 'OWNER' },
    { teamId: searchTeamId, teamName: 'Search', role: 'RESPONDER' },
  ],
}

export const responderMe: Me = {
  ...ownerMe,
  teams: [{ teamId: paymentsTeamId, teamName: 'Payments', role: 'RESPONDER' }],
}

function service(id: string, name: string, teamId = paymentsTeamId): Service {
  return {
    id,
    name,
    description: '',
    teamId,
    teamName: teamId === paymentsTeamId ? 'Payments' : 'Search',
    runbookUrl: null,
    createdAt: '2026-12-01T09:00:00Z',
    updatedAt: '2026-12-01T09:00:00Z',
  }
}

export const checkout = service('40000000-0000-0000-0000-000000000001', 'Checkout API')
export const ledger = service('40000000-0000-0000-0000-000000000002', 'Ledger')
export const crawler = service('40000000-0000-0000-0000-000000000003', 'Crawler', searchTeamId)
export const paymentsServices = [checkout, ledger]

export const restartSummary: PlaybookSummary = {
  id: '50000000-0000-0000-0000-000000000001',
  teamId: paymentsTeamId,
  title: 'Restart checkout',
  serviceIds: [checkout.id],
  createdAt: '2026-12-01T09:00:00Z',
  updatedAt: '2026-12-02T09:00:00Z',
}

export const ledgerSummary: PlaybookSummary = {
  id: '50000000-0000-0000-0000-000000000002',
  teamId: paymentsTeamId,
  title: 'Ledger drift',
  serviceIds: [ledger.id],
  createdAt: '2026-12-01T09:00:00Z',
  updatedAt: '2026-12-01T09:00:00Z',
}

export const crawlerSummary: PlaybookSummary = {
  id: '50000000-0000-0000-0000-000000000003',
  teamId: searchTeamId,
  title: 'Crawler stuck',
  serviceIds: [],
  createdAt: '2026-12-01T09:00:00Z',
  updatedAt: '2026-12-01T09:00:00Z',
}

const restartMarkdown = [
  'Owned by **payments**.',
  '',
  '# Restart the API',
  '',
  '```bash',
  'kubectl rollout restart deploy/<deployment> -n {{namespace}}',
  '```',
  '',
  '## Verify',
  '',
  '| Check | Expected |',
  '| --- | --- |',
  '| health | 200 |',
].join('\n')

export const restartPlaybook: Playbook = {
  ...restartSummary,
  markdown: restartMarkdown,
  sections: [
    { id: 's1', heading: '', level: 0, markdown: 'Owned by **payments**.', commands: [] },
    {
      id: 's2',
      heading: 'Restart the API',
      level: 1,
      markdown:
        '# Restart the API\n\n```bash\nkubectl rollout restart deploy/<deployment> -n {{namespace}}\n```',
      commands: [
        {
          id: 's2.c1',
          language: 'bash',
          template: 'kubectl rollout restart deploy/<deployment> -n {{namespace}}',
          placeholders: ['deployment', 'namespace'],
        },
      ],
    },
    {
      id: 's3',
      heading: 'Verify',
      level: 2,
      markdown: '## Verify\n\n| Check | Expected |\n| --- | --- |\n| health | 200 |',
      commands: [],
    },
  ],
}

export const restartHit: KnowledgeHit = {
  sourceType: 'PLAYBOOK',
  sourceId: restartSummary.id,
  sourceTitle: 'Restart checkout',
  sectionId: 's2',
  sectionHeading: 'Restart the API',
  excerpt: '# Restart the API\n\nkubectl rollout restart',
  score: 0.03,
}

export const apiError = (status: number, code: string, message = code) => ({
  status,
  body: { code, message, correlationId: 'test' },
})
