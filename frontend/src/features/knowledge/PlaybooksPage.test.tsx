import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { adminMe, mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import {
  apiError,
  checkout,
  crawler,
  crawlerSummary,
  ledgerSummary,
  ownerMe,
  paymentsServices,
  paymentsTeamId,
  responderMe,
  restartHit,
  restartSummary,
  searchTeamId,
} from './testData'

function routes(me: object, extra: Record<string, Parameters<typeof mockApi>[0][string]> = {}) {
  return {
    'GET /api/v1/me': { body: me },
    'GET /api/v1/services': (request: Request) => {
      const teamId = new URL(request.url).searchParams.get('teamId')
      return { body: teamId === searchTeamId ? [crawler] : paymentsServices }
    },
    [`GET /api/v1/teams/${paymentsTeamId}/playbooks`]: (request: Request) => {
      const serviceId = new URL(request.url).searchParams.get('serviceId')
      const all = [ledgerSummary, restartSummary]
      return { body: serviceId ? all.filter((p) => p.serviceIds.includes(serviceId)) : all }
    },
    [`GET /api/v1/teams/${searchTeamId}/playbooks`]: { body: [crawlerSummary] },
    ...extra,
  }
}

describe('PlaybooksPage', () => {
  it("lists the first team's playbooks with their services", async () => {
    mockApi(routes(responderMe))
    renderApp('/playbooks', { signedIn: true })

    const link = await screen.findByRole('link', { name: 'Restart checkout' })
    expect(link).toHaveAttribute('href', `/playbooks/${restartSummary.id}`)
    const row = screen.getByRole('row', { name: /Restart checkout/ })
    expect(await within(row).findByText('Checkout API')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ledger drift' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'New playbook' })).not.toBeInTheDocument()
  })

  it('switches team and filters by service', async () => {
    const { requests } = mockApi(routes(ownerMe))
    renderApp('/playbooks', { signedIn: true })
    expect(await screen.findByRole('link', { name: 'New playbook' })).toHaveAttribute(
      'href',
      `/playbooks/new?teamId=${paymentsTeamId}`,
    )
    await screen.findByRole('option', { name: 'Checkout API' })

    await userEvent.selectOptions(screen.getByLabelText('Service'), 'Checkout API')

    await waitFor(() => expect(screen.queryByRole('link', { name: 'Ledger drift' })).not.toBeInTheDocument())
    expect(screen.getByRole('link', { name: 'Restart checkout' })).toBeInTheDocument()
    expect(requests.some((r) => r.url.includes(`serviceId=${checkout.id}`))).toBe(true)

    await userEvent.selectOptions(screen.getByLabelText('Team'), 'Search')

    expect(await screen.findByRole('link', { name: 'Crawler stuck' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'New playbook' })).not.toBeInTheDocument()
  })

  it('shows an empty state', async () => {
    mockApi(routes(responderMe, { [`GET /api/v1/teams/${paymentsTeamId}/playbooks`]: { body: [] } }))
    renderApp('/playbooks', { signedIn: true })

    expect(await screen.findByText('No playbooks yet.')).toBeInTheDocument()
  })

  it('shows an error when playbooks cannot be loaded', async () => {
    mockApi(
      routes(responderMe, {
        [`GET /api/v1/teams/${paymentsTeamId}/playbooks`]: apiError(500, 'INTERNAL_ERROR'),
      }),
    )
    renderApp('/playbooks', { signedIn: true })

    expect(await screen.findByText('Could not load playbooks')).toBeInTheDocument()
  })

  it('tells users without a team that there is nothing to show', async () => {
    mockApi(routes({ ...responderMe, teams: [] }))
    renderApp('/playbooks', { signedIn: true })

    expect(await screen.findByText(/not a member of any team/)).toBeInTheDocument()
  })

  it('lets the administrator pick any team', async () => {
    mockApi(
      routes(adminMe, {
        'GET /api/v1/teams': {
          body: [
            {
              id: searchTeamId,
              name: 'Search',
              createdAt: '2026-12-01T09:00:00Z',
              memberCount: 1,
              owner: null,
            },
            {
              id: paymentsTeamId,
              name: 'Payments',
              createdAt: '2026-12-01T09:00:00Z',
              memberCount: 2,
              owner: null,
            },
          ],
        },
      }),
    )
    renderApp('/playbooks', { signedIn: true })

    expect(await screen.findByRole('link', { name: 'Restart checkout' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'New playbook' })).toBeInTheDocument()
  })

  it('searches the team knowledge and links to the matching section', async () => {
    const { requests } = mockApi(
      routes(responderMe, {
        [`POST /api/v1/teams/${paymentsTeamId}/knowledge/search`]: { body: [restartHit] },
      }),
    )
    renderApp('/playbooks', { signedIn: true })
    await screen.findByRole('link', { name: 'Restart checkout' })

    await userEvent.type(screen.getByLabelText('Search knowledge'), 'restart api{Enter}')

    const result = await screen.findByRole('link', { name: /Restart the API/ })
    expect(result).toHaveAttribute('href', `/playbooks/${restartSummary.id}#s2`)
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ query: 'restart api', limit: 8 })
  })

  it('shows when a search fails', async () => {
    mockApi(
      routes(responderMe, {
        [`POST /api/v1/teams/${paymentsTeamId}/knowledge/search`]: apiError(
          400,
          'INVALID_KNOWLEDGE_QUERY',
          'A search query is required',
        ),
      }),
    )
    renderApp('/playbooks', { signedIn: true })
    await screen.findByRole('link', { name: 'Restart checkout' })

    await userEvent.type(screen.getByLabelText('Search knowledge'), 'x{Enter}')

    expect(await screen.findByText('A search query is required')).toBeInTheDocument()
  })
})
