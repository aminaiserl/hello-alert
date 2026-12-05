import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import {
  apiError,
  checkoutDetail,
  checkoutOutage,
  incident,
  otto,
  paymentsTeam,
  paymentsTeamId,
  responderMe,
  secondAlert,
  timeline,
} from './testData'

type Routes = Parameters<typeof mockApi>[0]
const base = `/api/v1/incidents/${checkoutOutage.id}`

function routes(extra: Routes = {}): Routes {
  return {
    'GET /api/v1/me': { body: responderMe },
    'GET /api/v1/notifications': { body: { unreadCount: 0, items: [] } },
    [`GET ${base}`]: { body: checkoutDetail },
    [`GET ${base}/timeline`]: { body: timeline },
    ...extra,
  }
}

describe('IncidentDetailPage', () => {
  it('shows the incident, its alerts, timeline and the copilot and postmortem panels', async () => {
    mockApi(routes())
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    expect(await screen.findByRole('heading', { name: 'INC-42 Checkout outage' })).toBeInTheDocument()
    expect(screen.getAllByText('SEV1 Critical')).toHaveLength(2)
    expect(screen.getByText('Rita Responder', { selector: 'dd' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Payments slow' })).toHaveAttribute(
      'href',
      `/alerts/${secondAlert.id}`,
    )
    const entries = await screen.findByRole('list', { name: 'Timeline' })
    expect(within(entries).getByText('Rolled back to v41')).toBeInTheDocument()
    expect(within(entries).getByText(/Errors dropping/)).toBeInTheDocument()
    expect(within(entries).getByText('Ran: kubectl rollout restart')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Suggest next steps' })).toBeInTheDocument()
    expect(screen.getByText('Postmortem draft is not available yet.')).toBeInTheDocument()
  })

  it('moves the incident through its lifecycle', async () => {
    let status = 'OPEN'
    const { requests } = mockApi(
      routes({
        [`GET ${base}`]: () => ({
          body: { ...checkoutDetail, incident: incident({ status: status as 'OPEN' }) },
        }),
        [`POST ${base}/status`]: (request) => {
          status = 'INVESTIGATING'
          void request
          return { body: incident({ status: 'INVESTIGATING' }) }
        },
      }),
    )
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Start investigating' }))

    expect(await screen.findByRole('button', { name: 'Resolve' })).toBeInTheDocument()
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ status: 'INVESTIGATING' })
  })

  it('adds a note to the timeline', async () => {
    const { requests } = mockApi(routes({ [`POST ${base}/notes`]: { status: 201, body: timeline[1] } }))
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    await userEvent.type(await screen.findByLabelText('Add a note'), 'Database failover done')
    await userEvent.click(screen.getByRole('button', { name: 'Add note' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'POST')).toBe(true))
    expect(await requests.find((r) => r.method === 'POST')!.json()).toEqual({
      text: 'Database failover done',
    })
    await waitFor(() => expect(screen.getByLabelText('Add a note')).toHaveValue(''))
  })

  it('unlinks an alert and overrides the severity with a reason', async () => {
    const { requests } = mockApi(
      routes({
        [`DELETE ${base}/alerts/${secondAlert.id}`]: { body: checkoutOutage },
        [`POST ${base}/severity`]: { body: incident({ severity: 2, severityOverridden: true }) },
      }),
    )
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Unlink Payments slow' }))
    await userEvent.click(screen.getByRole('button', { name: 'Change severity' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.selectOptions(within(dialog).getByLabelText('New severity'), 'SEV2 High')
    await userEvent.type(within(dialog).getByLabelText('Reason'), 'Only one region')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(
      requests.filter((r) => r.method !== 'GET').map((r) => `${r.method} ${new URL(r.url).pathname}`),
    ).toEqual([`DELETE ${base}/alerts/${secondAlert.id}`, `POST ${base}/severity`])
  })

  it('hands the incident over to another team member as commander', async () => {
    let commander = checkoutDetail.commander
    const { requests } = mockApi(
      routes({
        [`GET ${base}`]: () => ({ body: { ...checkoutDetail, commander } }),
        [`GET /api/v1/teams/${paymentsTeamId}`]: { body: paymentsTeam },
        [`PUT ${base}/commander`]: () => {
          commander = { userId: otto.userId, fullName: otto.fullName }
          return { body: incident({ commanderId: otto.userId }) }
        },
      }),
    )
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Change commander' }))
    const dialog = await screen.findByRole('dialog')
    const picker = within(dialog).getByLabelText('New commander')
    await within(dialog).findByRole('option', { name: 'Otto Owner' })
    expect(picker).toHaveValue(responderMe.id)
    await userEvent.selectOptions(picker, 'Otto Owner')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const put = requests.find((r) => r.method === 'PUT')!
    expect(await put.json()).toEqual({ userId: otto.userId })
    expect(await screen.findByText('Otto Owner', { selector: 'dd' })).toBeInTheDocument()
  })

  it('shows why the commander could not be changed', async () => {
    mockApi(
      routes({
        [`GET /api/v1/teams/${paymentsTeamId}`]: { body: paymentsTeam },
        [`PUT ${base}/commander`]: apiError(400, 'INVALID_COMMANDER', 'The commander must be a team member'),
      }),
    )
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Change commander' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.selectOptions(
      within(dialog).getByLabelText('New commander'),
      await within(dialog).findByRole('option', { name: 'Otto Owner' }),
    )
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))

    expect(await within(dialog).findByText('The commander must be a team member')).toBeInTheDocument()
  })

  it('offers no commander change on a closed incident', async () => {
    mockApi(
      routes({
        [`GET ${base}`]: { body: { ...checkoutDetail, incident: incident({ status: 'CLOSED' }) } },
      }),
    )
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    expect(await screen.findByRole('heading', { name: 'INC-42 Checkout outage' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Change commander' })).not.toBeInTheDocument()
  })

  it('shows why a change failed', async () => {
    mockApi(
      routes({
        [`POST ${base}/status`]: apiError(409, 'ILLEGAL_INCIDENT_TRANSITION'),
      }),
    )
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Start investigating' }))

    expect(
      await screen.findByText('The incident changed in the meantime. Reload and try again.'),
    ).toBeInTheDocument()
  })

  it('shows an error when the incident cannot be loaded', async () => {
    mockApi(routes({ [`GET ${base}`]: apiError(403, 'NOT_A_TEAM_MEMBER') }))
    renderApp(`/incidents/${checkoutOutage.id}`, { signedIn: true })

    expect(await screen.findByText("Only members of the incident's team can do this.")).toBeInTheDocument()
  })
})
