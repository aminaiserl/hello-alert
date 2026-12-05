import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { apiError, checkoutOutage, crawlerIncident, responderMe, searchTeamId } from './testData'

function queryOf(url: URL): Record<string, string> {
  const query: Record<string, string> = {}
  url.searchParams.forEach((value, key) => (query[key] = value))
  return query
}

type Routes = Parameters<typeof mockApi>[0]

function routes(extra: Routes = {}): Routes {
  return {
    'GET /api/v1/me': { body: responderMe },
    'GET /api/v1/notifications': { body: { unreadCount: 0, items: [] } },
    'GET /api/v1/incidents': { body: [checkoutOutage, crawlerIncident] },
    ...extra,
  }
}

describe('IncidentsPage', () => {
  it('lists incidents of the user’s teams', async () => {
    mockApi(routes())
    renderApp('/incidents', { signedIn: true })

    const link = await screen.findByRole('link', { name: 'INC-42' })
    expect(link).toHaveAttribute('href', `/incidents/${checkoutOutage.id}`)
    const row = screen.getByRole('row', { name: /Crawler backlog/ })
    expect(within(row).getByText('SEV3 Moderate')).toBeInTheDocument()
    expect(within(row).getByText('Resolved')).toBeInTheDocument()
    expect(within(row).getByText('Search')).toBeInTheDocument()
  })

  it('filters by team and status', async () => {
    const { requests } = mockApi(routes())
    renderApp('/incidents', { signedIn: true })
    await screen.findByRole('link', { name: 'INC-42' })

    await userEvent.selectOptions(screen.getByLabelText('Team'), 'Search')
    await userEvent.selectOptions(screen.getByLabelText('Status'), 'Resolved')

    await waitFor(() => {
      const url = new URL(requests.filter((r) => r.url.includes('/api/v1/incidents')).at(-1)!.url)
      expect(queryOf(url)).toEqual({ teamId: searchTeamId, status: 'RESOLVED' })
    })
  })

  it('shows an empty state', async () => {
    mockApi(routes({ 'GET /api/v1/incidents': { body: [] } }))
    renderApp('/incidents', { signedIn: true })

    expect(await screen.findByText('No incidents match these filters.')).toBeInTheDocument()
  })

  it('shows an error when incidents cannot be loaded', async () => {
    mockApi(routes({ 'GET /api/v1/incidents': apiError(500, 'INTERNAL_ERROR') }))
    renderApp('/incidents', { signedIn: true })

    expect(await screen.findByText('Could not load incidents')).toBeInTheDocument()
  })
})
