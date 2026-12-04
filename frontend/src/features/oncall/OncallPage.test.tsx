import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import {
  aliceId,
  bobId,
  ownerMe,
  paymentsId,
  responderMe,
  rotation,
  searchId,
  settings,
  shift,
  shiftList,
  teamRoutes,
} from './testData'

const base = `/api/v1/teams/${paymentsId}/oncall`

describe('OncallPage', () => {
  it('shows who is on call now and the upcoming shifts, read-only for responders', async () => {
    mockApi({ 'GET /api/v1/me': { body: responderMe }, ...teamRoutes(paymentsId) })
    renderApp('/oncall', { signedIn: true })

    const now = await screen.findByRole('region', { name: 'On call now' })
    expect(await within(now).findByText('Alice Responder')).toBeInTheDocument()
    expect(within(now).getByText(/until Mon 7 Dec, 09:00/)).toBeInTheDocument()
    const upcoming = screen.getByRole('region', { name: 'Next 8 weeks' })
    expect(await within(upcoming).findByRole('cell', { name: 'Bob Responder' })).toBeInTheDocument()
    expect(within(upcoming).getByText(/Europe\/Berlin/)).toBeInTheDocument()
    const order = screen.getByRole('region', { name: 'Rotation' })
    expect(
      within(order)
        .getAllByRole('listitem')
        .map((item) => item.textContent),
    ).toEqual([expect.stringContaining('Alice Responder'), expect.stringContaining('Bob Responder')])
    expect(screen.queryByRole('button', { name: 'Save rotation' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save settings' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add override' })).not.toBeInTheDocument()
  })

  it('says when nobody is on call', async () => {
    mockApi({
      'GET /api/v1/me': { body: responderMe },
      ...teamRoutes(paymentsId),
      [`GET ${base}/current`]: { body: { at: '2026-12-04T10:00:00Z', shift: null } },
      [`GET ${base}/shifts`]: { body: { ...shiftList, shifts: [] } },
    })
    renderApp('/oncall', { signedIn: true })

    expect(await screen.findByText('Nobody is on call')).toBeInTheDocument()
    expect(await screen.findByText('No shifts scheduled in the next 8 weeks.')).toBeInTheDocument()
  })

  it('marks override shifts', async () => {
    mockApi({
      'GET /api/v1/me': { body: responderMe },
      ...teamRoutes(paymentsId),
      [`GET ${base}/current`]: {
        body: { at: '2026-12-04T10:00:00Z', shift: shift({ source: 'OVERRIDE', overrideId: 'o1' }) },
      },
    })
    renderApp('/oncall', { signedIn: true })

    const now = await screen.findByRole('region', { name: 'On call now' })
    expect(await within(now).findByText('Override')).toBeInTheDocument()
  })

  it('shows an error when the schedule cannot be loaded', async () => {
    const failure = { status: 500, body: { code: 'INTERNAL_ERROR', message: 'x', correlationId: 'c' } }
    mockApi({
      'GET /api/v1/me': { body: responderMe },
      ...teamRoutes(paymentsId),
      [`GET ${base}/current`]: failure,
      [`GET ${base}/shifts`]: failure,
    })
    renderApp('/oncall', { signedIn: true })

    expect(
      await screen.findByText('Could not load the on-call schedule', {}, { timeout: 4000 }),
    ).toBeInTheDocument()
  })

  it('tells users without a team that there is nothing to show', async () => {
    mockApi({ 'GET /api/v1/me': { body: { ...responderMe, teams: [] } } })
    renderApp('/oncall', { signedIn: true })

    expect(await screen.findByText(/You are not a member of any team/)).toBeInTheDocument()
  })

  it('switches between the user’s teams', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      ...teamRoutes(paymentsId),
      ...teamRoutes(searchId),
    })
    renderApp('/oncall', { signedIn: true })
    await screen.findByRole('button', { name: 'Save rotation' })

    await userEvent.selectOptions(screen.getByLabelText('Team'), 'Search')

    await waitFor(() =>
      expect(requests.some((r) => r.url.includes(`/teams/${searchId}/oncall/current`))).toBe(true),
    )
    // Olive is only a responder in Search.
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: 'Save rotation' })).not.toBeInTheDocument(),
    )
  })

  it('lets the owner reorder the rotation and add a member', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      ...teamRoutes(paymentsId),
      [`PUT ${base}/rotation`]: { body: rotation },
    })
    renderApp('/oncall', { signedIn: true })

    const order = await screen.findByRole('region', { name: 'Rotation' })
    await userEvent.click(await within(order).findByRole('button', { name: 'Move Bob Responder up' }))
    await userEvent.selectOptions(within(order).getByLabelText('Add to rotation'), 'Olive Owner')
    await userEvent.click(within(order).getByRole('button', { name: 'Add' }))
    await userEvent.click(within(order).getByRole('button', { name: 'Remove Alice Responder' }))
    await userEvent.click(within(order).getByRole('button', { name: 'Save rotation' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true))
    const put = requests.find((r) => r.method === 'PUT')!
    expect(await put.json()).toEqual({
      userIds: [bobId, '00000000-0000-0000-0000-0000000000a1'],
      startDate: '2026-11-30',
    })
  })

  it('lets the owner change the settings', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      ...teamRoutes(paymentsId),
      [`PUT ${base}/settings`]: { body: settings },
    })
    renderApp('/oncall', { signedIn: true })

    const form = await screen.findByRole('region', { name: 'Settings' })
    await waitFor(() => expect(within(form).getByLabelText('Timezone')).toHaveValue('Europe/Berlin'))
    await userEvent.clear(within(form).getByLabelText('Timezone'))
    await userEvent.type(within(form).getByLabelText('Timezone'), 'America/New_York')
    await userEvent.selectOptions(within(form).getByLabelText('Handoff day'), 'Friday')
    await userEvent.clear(within(form).getByLabelText('Handoff time'))
    await userEvent.type(within(form).getByLabelText('Handoff time'), '17:00')
    await userEvent.clear(within(form).getByLabelText('Acknowledgement timeout (minutes)'))
    await userEvent.type(within(form).getByLabelText('Acknowledgement timeout (minutes)'), '15')
    await userEvent.click(within(form).getByRole('button', { name: 'Save settings' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true))
    const put = requests.find((r) => r.method === 'PUT')!
    expect(await put.json()).toEqual({
      timezone: 'America/New_York',
      handoffDay: 'FRIDAY',
      handoffTime: '17:00',
      ackTimeoutMinutes: 15,
    })
  })

  it('shows why the settings were rejected', async () => {
    mockApi({
      'GET /api/v1/me': { body: ownerMe },
      ...teamRoutes(paymentsId),
      [`PUT ${base}/settings`]: {
        status: 400,
        body: {
          code: 'INVALID_ONCALL_SETTINGS',
          message: 'The timezone must be an IANA name',
          correlationId: 'c',
        },
      },
    })
    renderApp('/oncall', { signedIn: true })

    const form = await screen.findByRole('region', { name: 'Settings' })
    await userEvent.click(await within(form).findByRole('button', { name: 'Save settings' }))

    expect(await within(form).findByRole('alert')).toHaveTextContent('The timezone must be an IANA name')
  })

  it('lets the owner add an override in the team timezone and delete one', async () => {
    const existing = {
      id: 'o-1',
      userId: bobId,
      fullName: 'Bob Responder',
      startsAt: '2026-12-20T08:00:00Z',
      endsAt: '2026-12-21T08:00:00Z',
      createdBy: 'x',
      createdAt: '2026-12-01T08:00:00Z',
    }
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      ...teamRoutes(paymentsId),
      [`GET ${base}/overrides`]: { body: [existing] },
      [`POST ${base}/overrides`]: { status: 201, body: { ...existing, id: 'o-2' } },
      [`DELETE ${base}/overrides/o-1`]: { status: 204 },
    })
    renderApp('/oncall', { signedIn: true })

    const section = await screen.findByRole('region', { name: 'Overrides' })
    expect(await within(section).findByText(/Sun 20 Dec, 09:00/)).toBeInTheDocument()
    await userEvent.selectOptions(await within(section).findByLabelText('Responder'), 'Alice Responder')
    await userEvent.clear(within(section).getByLabelText('Starts'))
    await userEvent.type(within(section).getByLabelText('Starts'), '2026-12-10T09:00')
    await userEvent.clear(within(section).getByLabelText('Ends'))
    await userEvent.type(within(section).getByLabelText('Ends'), '2026-12-11T09:00')
    await userEvent.click(within(section).getByRole('button', { name: 'Add override' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'POST')).toBe(true))
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      userId: aliceId,
      startsAt: '2026-12-10T08:00:00.000Z',
      endsAt: '2026-12-11T08:00:00.000Z',
    })

    await userEvent.click(within(section).getByRole('button', { name: /Delete override for Bob Responder/ }))
    await waitFor(() => expect(requests.some((r) => r.method === 'DELETE')).toBe(true))
  })

  it('shows why an override was rejected', async () => {
    mockApi({
      'GET /api/v1/me': { body: ownerMe },
      ...teamRoutes(paymentsId),
      [`POST ${base}/overrides`]: {
        status: 400,
        body: {
          code: 'INVALID_OVERRIDE',
          message: 'An override must end after it starts',
          correlationId: 'c',
        },
      },
    })
    renderApp('/oncall', { signedIn: true })

    const section = await screen.findByRole('region', { name: 'Overrides' })
    await within(section).findByRole('option', { name: 'Alice Responder' })
    await userEvent.click(within(section).getByRole('button', { name: 'Add override' }))

    expect(await within(section).findByRole('alert')).toHaveTextContent(
      'An override must end after it starts',
    )
  })
})
