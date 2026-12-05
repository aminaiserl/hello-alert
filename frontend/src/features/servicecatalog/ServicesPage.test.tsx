import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { adminMe, mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { allServices, checkout, crawler, ledger, paymentsTeamId, searchTeamId } from './testData'

const ownerMe = {
  id: '00000000-0000-0000-0000-000000000002',
  email: 'owner@example.com',
  fullName: 'Olive Owner',
  isAdmin: false,
  teams: [
    { teamId: paymentsTeamId, teamName: 'Payments', role: 'OWNER' },
    { teamId: searchTeamId, teamName: 'Search', role: 'RESPONDER' },
  ],
}

const responderMe = {
  ...ownerMe,
  teams: [{ teamId: paymentsTeamId, teamName: 'Payments', role: 'RESPONDER' }],
}

const billing = team('10000000-0000-0000-0000-000000000003', 'Billing')

function team(id: string, name: string) {
  return {
    id,
    name,
    description: null,
    createdAt: '2026-11-01T00:00:00Z',
    owner: null,
    memberCount: 1,
    myRole: null,
  }
}

function rowOf(name: string) {
  return screen.getByRole('row', { name: new RegExp(name) })
}

describe('ServicesPage', () => {
  it('lists every service with its team and hides management controls from non-owners', async () => {
    mockApi({ 'GET /api/v1/me': { body: responderMe }, 'GET /api/v1/services': { body: allServices } })
    renderApp('/services', { signedIn: true })

    expect(await screen.findByRole('cell', { name: 'Checkout API' })).toBeInTheDocument()
    expect(within(rowOf('Crawler')).getByText('Search')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Runbook for Checkout API' })).toHaveAttribute(
      'href',
      'https://runbooks.example/checkout',
    )
    expect(screen.queryByRole('button', { name: 'New service' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Edit/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Archive/ })).not.toBeInTheDocument()
  })

  it('filters by team and searches by text', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: responderMe },
      'GET /api/v1/services': (request) => {
        const url = new URL(request.url)
        const teamId = url.searchParams.get('teamId')
        const query = url.searchParams.get('query')?.toLowerCase()
        return {
          body: allServices.filter(
            (s) => (!teamId || s.teamId === teamId) && (!query || s.name.toLowerCase().includes(query)),
          ),
        }
      },
    })
    renderApp('/services', { signedIn: true })
    await screen.findByRole('cell', { name: 'Crawler' })

    await userEvent.selectOptions(screen.getByLabelText('Team'), 'Search')

    await waitFor(() => expect(screen.queryByRole('cell', { name: 'Checkout API' })).not.toBeInTheDocument())
    expect(screen.getByRole('cell', { name: 'Crawler' })).toBeInTheDocument()

    await userEvent.selectOptions(screen.getByLabelText('Team'), 'All teams')
    await userEvent.type(screen.getByLabelText('Search services'), 'ledg')

    await waitFor(() => expect(screen.queryByRole('cell', { name: 'Crawler' })).not.toBeInTheDocument())
    expect(screen.getByRole('cell', { name: 'Ledger' })).toBeInTheDocument()
    const urls = requests.map((r) => r.url)
    expect(urls.some((u) => u.includes(`teamId=${searchTeamId}`))).toBe(true)
    expect(urls.some((u) => u.includes('query=ledg'))).toBe(true)
  })

  it('shows an empty state', async () => {
    mockApi({ 'GET /api/v1/me': { body: responderMe }, 'GET /api/v1/services': { body: [] } })
    renderApp('/services', { signedIn: true })

    expect(await screen.findByText('No services found.')).toBeInTheDocument()
  })

  it('shows an error when services cannot be loaded', async () => {
    mockApi({
      'GET /api/v1/me': { body: responderMe },
      'GET /api/v1/services': {
        status: 500,
        body: { code: 'INTERNAL_ERROR', message: 'x', correlationId: 'c' },
      },
    })
    renderApp('/services', { signedIn: true })

    expect(await screen.findByText('Could not load services', {}, { timeout: 4000 })).toBeInTheDocument()
  })

  it('lets an owner create a service for their team', async () => {
    let created = false
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/services': () => ({
        body: created ? [...allServices, { ...ledger, id: 'new', name: 'Wallet' }] : allServices,
      }),
      [`POST /api/v1/teams/${paymentsTeamId}/services`]: () => {
        created = true
        return { status: 201, body: { ...ledger, id: 'new', name: 'Wallet' } }
      },
    })
    renderApp('/services', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'New service' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByLabelText('Team')).toHaveDisplayValue('Payments')
    expect(within(within(dialog).getByLabelText('Team')).getAllByRole('option')).toHaveLength(1)
    await userEvent.type(within(dialog).getByLabelText('Name'), 'Wallet')
    await userEvent.type(within(dialog).getByLabelText('Description'), 'Stores cards')
    await userEvent.type(within(dialog).getByLabelText('Runbook link'), 'https://runbooks.example/wallet')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create service' }))

    expect(await screen.findByRole('cell', { name: 'Wallet' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      name: 'Wallet',
      description: 'Stores cards',
      runbookUrl: 'https://runbooks.example/wallet',
    })
  })

  it('shows why a service could not be created', async () => {
    mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/services': { body: allServices },
      [`POST /api/v1/teams/${paymentsTeamId}/services`]: {
        status: 409,
        body: { code: 'SERVICE_NAME_TAKEN', message: 'taken', correlationId: 'c' },
      },
    })
    renderApp('/services', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'New service' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Name'), 'Ledger')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create service' }))

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'A service with this name already exists',
    )
  })

  it('lets an owner edit only their own team services', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/services': { body: allServices },
      [`PATCH /api/v1/services/${checkout.id}`]: {
        body: { ...checkout, name: 'Checkout v2', runbookUrl: null },
      },
    })
    renderApp('/services', { signedIn: true })

    await screen.findByRole('cell', { name: 'Checkout API' })
    expect(within(rowOf('Crawler')).queryByRole('button', { name: /Edit/ })).not.toBeInTheDocument()
    await userEvent.click(within(rowOf('Checkout API')).getByRole('button', { name: 'Edit Checkout API' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByLabelText('Description')).toHaveValue('Takes payments')
    await userEvent.clear(within(dialog).getByLabelText('Name'))
    await userEvent.type(within(dialog).getByLabelText('Name'), 'Checkout v2')
    await userEvent.clear(within(dialog).getByLabelText('Runbook link'))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save changes' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const patch = requests.find((r) => r.method === 'PATCH')!
    expect(await patch.json()).toEqual({ name: 'Checkout v2', description: 'Takes payments', runbookUrl: '' })
  })

  it('lets an owner archive a service after confirming', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/services': { body: allServices },
      [`POST /api/v1/services/${ledger.id}/archive`]: { status: 204 },
    })
    renderApp('/services', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Archive Ledger' }))
    const dialog = await screen.findByRole('dialog')
    expect(dialog).toHaveTextContent('Archive Ledger?')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Archive' }))

    await waitFor(() =>
      expect(requests.some((r) => r.method === 'POST' && r.url.endsWith('/archive'))).toBe(true),
    )
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('lets the administrator reassign a service to another team', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/services': { body: allServices },
      'GET /api/v1/teams': { body: [team(paymentsTeamId, 'Payments'), team(searchTeamId, 'Search')] },
      [`POST /api/v1/services/${crawler.id}/reassign`]: {
        body: { ...crawler, teamId: paymentsTeamId, teamName: 'Payments' },
      },
    })
    renderApp('/services', { signedIn: true })

    expect(await screen.findByRole('button', { name: 'New service' })).toBeInTheDocument()
    await userEvent.click(within(rowOf('Crawler')).getByRole('button', { name: 'Reassign Crawler' }))
    const dialog = await screen.findByRole('dialog')
    expect(dialog).toHaveTextContent('Existing alerts and incidents keep their team')
    await userEvent.selectOptions(within(dialog).getByLabelText('New owning team'), 'Payments')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Reassign' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const post = requests.find((r) => r.url.endsWith('/reassign'))!
    expect(await post.json()).toEqual({ teamId: paymentsTeamId })
  })

  it('offers the administrator every team, also those without services', async () => {
    mockApi({
      'GET /api/v1/me': { body: { ...adminMe, teams: [] } },
      'GET /api/v1/services': { body: [crawler] },
      'GET /api/v1/teams': {
        body: [team(paymentsTeamId, 'Payments'), team(searchTeamId, 'Search'), billing],
      },
    })
    renderApp('/services', { signedIn: true })

    await waitFor(() =>
      expect(
        within(screen.getByLabelText('Team'))
          .getAllByRole('option')
          .map((o) => o.textContent),
      ).toEqual(['All teams', 'Billing', 'Payments', 'Search']),
    )
    await userEvent.click(screen.getByRole('button', { name: 'New service' }))
    const create = await screen.findByRole('dialog')
    await waitFor(() =>
      expect(
        within(within(create).getByLabelText('Team'))
          .getAllByRole('option')
          .map((o) => o.textContent),
      ).toEqual(['Billing', 'Payments', 'Search']),
    )
    await userEvent.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    await userEvent.click(within(rowOf('Crawler')).getByRole('button', { name: 'Reassign Crawler' }))
    const reassign = await screen.findByRole('dialog')
    expect(
      within(within(reassign).getByLabelText('New owning team'))
        .getAllByRole('option')
        .map((o) => o.textContent),
    ).toEqual(['Billing', 'Payments'])
  })

  it('does not offer reassignment to team owners', async () => {
    mockApi({ 'GET /api/v1/me': { body: ownerMe }, 'GET /api/v1/services': { body: allServices } })
    renderApp('/services', { signedIn: true })

    await screen.findByRole('cell', { name: 'Checkout API' })
    expect(screen.queryByRole('button', { name: /Reassign/ })).not.toBeInTheDocument()
  })
})
