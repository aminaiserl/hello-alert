import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import {
  alert,
  apiError,
  checkoutDetail,
  checkoutDown,
  outsiderMe,
  paymentsTeamId,
  responderMe,
} from './testData'

type Routes = Parameters<typeof mockApi>[0]

const incident = {
  id: 'a0000000-0000-0000-0000-000000000001',
  teamId: paymentsTeamId,
  number: 7,
  key: 'INC-7',
  title: 'Checkout outage',
  status: 'INVESTIGATING',
  severity: 1,
  severityOverridden: false,
  commanderId: responderMe.id,
  createdBy: responderMe.id,
  openedAt: '2026-12-04T10:05:00Z',
  updatedAt: '2026-12-04T10:05:00Z',
  resolvedAt: null,
  closedAt: null,
}

function routes(me: object, extra: Routes = {}): Routes {
  return {
    'GET /api/v1/me': { body: me },
    'GET /api/v1/notifications': { body: { unreadCount: 0, items: [] } },
    [`GET /api/v1/alerts/${checkoutDown.id}`]: { body: checkoutDetail },
    'GET /api/v1/incidents': (request: Request) => {
      const params = new URL(request.url).searchParams
      return { body: params.get('alertId') ? [] : [incident] }
    },
    ...extra,
  }
}

describe('AlertDetailPage', () => {
  it('shows the alert with its routing and audit history', async () => {
    mockApi(routes(responderMe))
    renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    expect(await screen.findByRole('heading', { name: 'Checkout is down' })).toBeInTheDocument()
    expect(screen.getByText('502 on every request')).toBeInTheDocument()
    expect(screen.getByText('Paul Reporter')).toBeInTheDocument()
    const history = screen.getByRole('list', { name: 'History' })
    expect(within(history).getByText('Reported by Paul Reporter')).toBeInTheDocument()
    expect(within(history).getByText('Notified the on-call responder: Rita Responder')).toBeInTheDocument()
    expect(within(history).getByText('Rita Responder changed severity from SEV2 to SEV1')).toBeInTheDocument()
    expect(within(history).getByText('Card payments fail too')).toBeInTheDocument()
    expect(screen.getByText(/Escalates at/)).toBeInTheDocument()
  })

  it('acknowledges the alert and changes its severity with a reason', async () => {
    const { requests } = mockApi(
      routes(responderMe, {
        [`POST /api/v1/alerts/${checkoutDown.id}/acknowledge`]: { body: alert({ status: 'ACKNOWLEDGED' }) },
        [`POST /api/v1/alerts/${checkoutDown.id}/severity`]: { body: alert({ severity: 2 }) },
      }),
    )
    renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Acknowledge' }))
    await userEvent.click(screen.getByRole('button', { name: 'Change severity' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.selectOptions(within(dialog).getByLabelText('New severity'), 'SEV2 High')
    await userEvent.type(within(dialog).getByLabelText('Reason'), 'Only some cards')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const posts = requests.filter((r) => r.method === 'POST')
    expect(posts.map((r) => new URL(r.url).pathname)).toEqual([
      `/api/v1/alerts/${checkoutDown.id}/acknowledge`,
      `/api/v1/alerts/${checkoutDown.id}/severity`,
    ])
    expect(await posts[1].json()).toEqual({ severity: 2, reason: 'Only some cards' })
  })

  it('creates an incident from the alert and opens it', async () => {
    const { requests } = mockApi(
      routes(responderMe, {
        'POST /api/v1/incidents': {
          status: 201,
          body: { incident, teamName: 'Payments', commander: null, alerts: [] },
        },
        [`GET /api/v1/incidents/${incident.id}`]: {
          body: { incident, teamName: 'Payments', commander: null, alerts: [] },
        },
        [`GET /api/v1/incidents/${incident.id}/timeline`]: { body: [] },
      }),
    )
    const { router } = renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Create incident' }))

    await waitFor(() => expect(router.state.location.pathname).toBe(`/incidents/${incident.id}`))
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ alertIds: [checkoutDown.id] })
  })

  it('links the alert to an open incident of its team', async () => {
    const { requests } = mockApi(
      routes(responderMe, {
        [`POST /api/v1/incidents/${incident.id}/alerts`]: { body: incident },
      }),
    )
    renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    await userEvent.selectOptions(await screen.findByLabelText('Link to incident'), 'INC-7 Checkout outage')
    await userEvent.click(screen.getByRole('button', { name: 'Link' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'POST')).toBe(true))
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ alertId: checkoutDown.id })
  })

  it('shows the incident the alert belongs to', async () => {
    mockApi(routes(responderMe, { 'GET /api/v1/incidents': { body: [incident] } }))
    renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    const link = await screen.findByRole('link', { name: /INC-7/ })
    expect(link).toHaveAttribute('href', `/incidents/${incident.id}`)
    expect(screen.queryByRole('button', { name: 'Create incident' })).not.toBeInTheDocument()
  })

  it('hides the controls from reporters outside the team', async () => {
    mockApi(routes(outsiderMe))
    renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    expect(await screen.findByRole('heading', { name: 'Checkout is down' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Acknowledge' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Create incident' })).not.toBeInTheDocument()
  })

  it('shows an error when the alert cannot be loaded', async () => {
    mockApi(
      routes(responderMe, { [`GET /api/v1/alerts/${checkoutDown.id}`]: apiError(404, 'ALERT_NOT_FOUND') }),
    )
    renderApp(`/alerts/${checkoutDown.id}`, { signedIn: true })

    expect(await screen.findByText('This alert no longer exists.')).toBeInTheDocument()
  })
})
