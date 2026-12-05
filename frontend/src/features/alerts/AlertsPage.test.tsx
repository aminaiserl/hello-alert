import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import {
  alert,
  apiError,
  checkoutDown,
  checkoutService,
  crawlerStuck,
  ledgerSlow,
  outsiderMe,
  paymentsTeamId,
  responderMe,
} from './testData'

function queryOf(url: URL): Record<string, string> {
  const query: Record<string, string> = {}
  url.searchParams.forEach((value, key) => (query[key] = value))
  return query
}

type Routes = Parameters<typeof mockApi>[0]

function routes(me: object, extra: Routes = {}): Routes {
  return {
    'GET /api/v1/me': { body: me },
    'GET /api/v1/notifications': { body: { unreadCount: 0, items: [] } },
    'GET /api/v1/services': { body: [checkoutService] },
    'GET /api/v1/alerts': { body: [checkoutDown, ledgerSlow, crawlerStuck] },
    ...extra,
  }
}

describe('AlertsPage', () => {
  it('lists alerts with severity, status and routing', async () => {
    mockApi(routes(responderMe))
    renderApp('/alerts', { signedIn: true })

    const link = await screen.findByRole('link', { name: 'Checkout is down' })
    expect(link).toHaveAttribute('href', `/alerts/${checkoutDown.id}`)
    const row = screen.getByRole('row', { name: /Ledger slow/ })
    expect(within(row).getByText('SEV3 Moderate')).toBeInTheDocument()
    expect(within(row).getByText('Acknowledged')).toBeInTheDocument()
    expect(within(row).getByText('Needs attention')).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /Crawler stuck/ })).toHaveTextContent('Search')
  })

  it('sends the filters to the server', async () => {
    const { requests } = mockApi(routes(responderMe))
    renderApp('/alerts', { signedIn: true })
    await screen.findByRole('link', { name: 'Checkout is down' })

    await userEvent.selectOptions(screen.getByLabelText('Team'), 'Payments')
    await userEvent.selectOptions(screen.getByLabelText('Status'), 'Acknowledged')
    await userEvent.selectOptions(screen.getByLabelText('Severity'), 'SEV1 Critical')
    await userEvent.click(screen.getByLabelText('Reported by me'))

    await waitFor(() => {
      const url = new URL(requests.filter((r) => r.url.includes('/api/v1/alerts')).at(-1)!.url)
      expect(queryOf(url)).toEqual({
        teamId: paymentsTeamId,
        status: 'ACKNOWLEDGED',
        severity: '1',
        mine: 'true',
      })
    })
  })

  it('lets team members acknowledge and resolve alerts', async () => {
    const { requests } = mockApi(
      routes(responderMe, {
        [`POST /api/v1/alerts/${checkoutDown.id}/acknowledge`]: { body: alert({ status: 'ACKNOWLEDGED' }) },
        [`POST /api/v1/alerts/${ledgerSlow.id}/resolve`]: { body: { ...ledgerSlow, status: 'RESOLVED' } },
      }),
    )
    renderApp('/alerts', { signedIn: true })

    const row = await screen.findByRole('row', { name: /Checkout is down/ })
    await userEvent.click(within(row).getByRole('button', { name: 'Acknowledge' }))
    await userEvent.click(
      within(screen.getByRole('row', { name: /Ledger slow/ })).getByRole('button', { name: 'Resolve' }),
    )

    await waitFor(() =>
      expect(requests.filter((r) => r.method === 'POST').map((r) => new URL(r.url).pathname)).toEqual([
        `/api/v1/alerts/${checkoutDown.id}/acknowledge`,
        `/api/v1/alerts/${ledgerSlow.id}/resolve`,
      ]),
    )
    expect(
      within(screen.getByRole('row', { name: /Crawler stuck/ })).queryByRole('button'),
    ).not.toBeInTheDocument()
  })

  it('reports an alert against a service', async () => {
    const { requests } = mockApi(
      routes(outsiderMe, {
        'POST /api/v1/alerts': { status: 201, body: alert({ title: 'Payments failing' }) },
      }),
    )
    renderApp('/alerts', { signedIn: true })
    await screen.findByRole('link', { name: 'Checkout is down' })

    await userEvent.click(screen.getByRole('button', { name: 'Report alert' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Title'), 'Payments failing')
    await userEvent.click(within(dialog).getByLabelText('Service'))
    await userEvent.click(await within(dialog).findByRole('option', { name: /Checkout API/ }))
    await userEvent.click(within(dialog).getByLabelText(/SEV1 Critical/))
    await userEvent.type(within(dialog).getByLabelText('Description'), 'Cards declined')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Report' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      title: 'Payments failing',
      description: 'Cards declined',
      serviceId: checkoutService.id,
      severity: 1,
    })
    expect(await screen.findByText('Alert reported to Payments')).toBeInTheDocument()
  })

  it('shows why reporting failed', async () => {
    mockApi(
      routes(outsiderMe, {
        'POST /api/v1/alerts': apiError(400, 'INVALID_ALERT', 'The service does not exist or was archived'),
      }),
    )
    renderApp('/alerts', { signedIn: true })
    await screen.findByRole('link', { name: 'Checkout is down' })

    await userEvent.click(screen.getByRole('button', { name: 'Report alert' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Title'), 'x')
    await userEvent.click(within(dialog).getByLabelText('Service'))
    await userEvent.click(await within(dialog).findByRole('option', { name: /Checkout API/ }))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Report' }))

    expect(await within(dialog).findByText('The service does not exist or was archived')).toBeInTheDocument()
  })

  it('shows an error when alerts cannot be loaded', async () => {
    mockApi(routes(responderMe, { 'GET /api/v1/alerts': apiError(500, 'INTERNAL_ERROR') }))
    renderApp('/alerts', { signedIn: true })

    expect(await screen.findByText('Could not load alerts')).toBeInTheDocument()
  })

  it('shows an empty state', async () => {
    mockApi(routes(responderMe, { 'GET /api/v1/alerts': { body: [] } }))
    renderApp('/alerts', { signedIn: true })

    expect(await screen.findByText('No alerts match these filters.')).toBeInTheDocument()
  })
})
