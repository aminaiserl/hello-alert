import { configure, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { adminMe, mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { apiError, ownerMe, paymentsDetail, responderMe, userPage } from './testData'

// Dialog-heavy flows are slow on loaded CI machines.
configure({ asyncUtilTimeout: 5000 })

const responderView = { ...paymentsDetail, myRole: 'RESPONDER' as const }

const meRequests = (requests: Request[]) =>
  requests.filter((r) => r.method === 'GET' && new URL(r.url).pathname === '/api/v1/me').length

describe('Team detail page', { timeout: 30_000 }, () => {
  it('shows the team and its members', async () => {
    mockApi({ 'GET /api/v1/me': { body: responderMe }, 'GET /api/v1/teams/t-pay': { body: responderView } })
    renderApp('/teams/t-pay', { signedIn: true })

    expect(await screen.findByRole('heading', { name: 'Payments' })).toBeInTheDocument()
    const table = screen.getByRole('table')
    expect(within(table).getByText('Olive Owner')).toBeInTheDocument()
    expect(within(table).getByText('Rae Responder')).toBeInTheDocument()
  })

  it('hides membership controls from responders', async () => {
    mockApi({ 'GET /api/v1/me': { body: responderMe }, 'GET /api/v1/teams/t-pay': { body: responderView } })
    renderApp('/teams/t-pay', { signedIn: true })

    await screen.findByRole('heading', { name: 'Payments' })
    expect(screen.queryByLabelText('Member email')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Remove/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Transfer ownership' })).not.toBeInTheDocument()
  })

  it('lets the owner add a member by email and refreshes their own teams', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/teams/t-pay': { body: paymentsDetail },
      'POST /api/v1/teams/t-pay/members': {
        status: 201,
        body: { userId: 'u-kim', email: 'kim@example.com', fullName: 'Kim Lee', role: 'RESPONDER' },
      },
    })
    renderApp('/teams/t-pay', { signedIn: true })

    await userEvent.type(await screen.findByLabelText('Member email'), 'kim@example.com')
    const meCallsBefore = meRequests(requests)
    await userEvent.click(screen.getByRole('button', { name: 'Add member' }))

    expect(await screen.findByText('Kim Lee added')).toBeInTheDocument()
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ email: 'kim@example.com' })
    await waitFor(() => expect(meRequests(requests)).toBeGreaterThan(meCallsBefore))
  })

  it('shows why adding a member failed', async () => {
    mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/teams/t-pay': { body: paymentsDetail },
      'POST /api/v1/teams/t-pay/members': apiError(404, 'USER_NOT_FOUND', 'No active user was found'),
    })
    renderApp('/teams/t-pay', { signedIn: true })

    await userEvent.type(await screen.findByLabelText('Member email'), 'ghost@example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Add member' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('No active user was found')
  })

  it('lets the owner remove a responder but not the owner', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/teams/t-pay': { body: paymentsDetail },
      'DELETE /api/v1/teams/t-pay/members/u-resp': { status: 204 },
    })
    renderApp('/teams/t-pay', { signedIn: true })

    await screen.findByRole('heading', { name: 'Payments' })
    expect(screen.queryByRole('button', { name: 'Remove Olive Owner' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Remove Rae Responder' }))
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Remove' }))

    expect(await screen.findByText('Rae Responder removed')).toBeInTheDocument()
    expect(requests.some((r) => r.method === 'DELETE')).toBe(true)
  })

  it('lets the administrator transfer ownership', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/teams/t-pay': { body: { ...paymentsDetail, myRole: null } },
      'GET /api/v1/users': { body: userPage() },
      'POST /api/v1/teams/t-pay/ownership': { status: 204 },
    })
    renderApp('/teams/t-pay', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Transfer ownership' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Search users'), 'max')
    await userEvent.click(await within(dialog).findByRole('button', { name: /Max Mustermann/ }))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Transfer' }))

    expect(await screen.findByText('Max Mustermann is now the owner')).toBeInTheDocument()
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ userId: 'u-max' })
  })

  it('explains when the user may not see the team', async () => {
    mockApi({
      'GET /api/v1/me': { body: responderMe },
      'GET /api/v1/teams/t-other': apiError(403, 'NOT_A_TEAM_MEMBER', 'You are not a member of this team'),
    })
    renderApp('/teams/t-other', { signedIn: true })

    expect(await screen.findByRole('alert')).toHaveTextContent('You are not a member of this team')
  })
})
