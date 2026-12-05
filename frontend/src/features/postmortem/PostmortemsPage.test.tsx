import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { apiError, incidentId, responderMe, searchTeamId, summary } from './testData'

type Routes = Parameters<typeof mockApi>[0]

const crawler = summary({
  id: 'e0000000-0000-0000-0000-000000000002',
  incidentId: 'b0000000-0000-0000-0000-000000000002',
  teamId: searchTeamId,
  title: 'INC-3: Crawler backlog',
  status: 'APPROVED',
  approvedAt: '2026-12-04T13:00:00Z',
})

function routes(extra: Routes = {}): Routes {
  return {
    'GET /api/v1/me': { body: responderMe },
    'GET /api/v1/notifications': { body: { unreadCount: 0, items: [] } },
    'GET /api/v1/postmortems': { body: [summary(), crawler] },
    ...extra,
  }
}

describe('PostmortemsPage', () => {
  it('lists postmortems of the user’s teams, linking to their incidents', async () => {
    mockApi(routes())
    renderApp('/postmortems', { signedIn: true })

    const link = await screen.findByRole('link', { name: 'INC-42: Checkout outage' })
    expect(link).toHaveAttribute('href', `/incidents/${incidentId}`)
    const row = screen.getByRole('row', { name: /Crawler backlog/ })
    expect(within(row).getByText('Approved')).toBeInTheDocument()
    expect(within(row).getByText('Search')).toBeInTheDocument()
  })

  it('filters by status', async () => {
    const { requests } = mockApi(routes())
    renderApp('/postmortems', { signedIn: true })
    await screen.findByRole('link', { name: 'INC-42: Checkout outage' })

    await userEvent.selectOptions(screen.getByLabelText('Status'), 'Approved')

    await waitFor(() =>
      expect(requests.some((r) => new URL(r.url).searchParams.get('status') === 'APPROVED')).toBe(true),
    )
  })

  it('says when nothing matches', async () => {
    mockApi(routes({ 'GET /api/v1/postmortems': { body: [] } }))
    renderApp('/postmortems', { signedIn: true })

    expect(await screen.findByText('No postmortems match this filter.')).toBeInTheDocument()
  })

  it('shows an error when the list cannot be loaded', async () => {
    mockApi(routes({ 'GET /api/v1/postmortems': apiError(500, 'INTERNAL_ERROR') }))
    renderApp('/postmortems', { signedIn: true })

    expect(await screen.findByText('Could not load postmortems')).toBeInTheDocument()
  })
})
