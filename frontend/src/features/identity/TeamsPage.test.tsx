import { configure, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { adminMe, mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { apiError, ownerMe, paymentsSummary, searchSummary, userPage } from './testData'

// Dialog-heavy flows are slow on loaded CI machines.
configure({ asyncUtilTimeout: 5000 })

describe('Teams page', { timeout: 30_000 }, () => {
  it('shows a member their own teams with their role and no create button', async () => {
    mockApi({ 'GET /api/v1/me': { body: ownerMe }, 'GET /api/v1/teams': { body: [paymentsSummary] } })
    renderApp('/teams', { signedIn: true })

    const row = (await screen.findByRole('link', { name: 'Payments' })).closest('tr')!
    expect(within(row).getByText('Owner')).toBeInTheDocument()
    expect(within(row).getByText('Olive Owner')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Create team' })).not.toBeInTheDocument()
  })

  it('links each team to its detail page', async () => {
    mockApi({ 'GET /api/v1/me': { body: ownerMe }, 'GET /api/v1/teams': { body: [paymentsSummary] } })
    renderApp('/teams', { signedIn: true })

    expect(await screen.findByRole('link', { name: 'Payments' })).toHaveAttribute('href', '/teams/t-pay')
  })

  it('lets the administrator create a team with a new owner', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/teams': { body: [paymentsSummary, searchSummary] },
      'POST /api/v1/teams': { status: 201, body: { id: 't-new', name: 'Billing' } },
    })
    renderApp('/teams', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Create team' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Team name'), 'Billing')
    await userEvent.type(within(dialog).getByLabelText('Owner email'), 'bea@example.com')
    await userEvent.type(within(dialog).getByLabelText('Owner full name'), 'Bea Billing')
    await userEvent.type(within(dialog).getByLabelText('Initial password'), 'secret-pw')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect(await screen.findByText('Team Billing created')).toBeInTheDocument()
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      name: 'Billing',
      owner: { email: 'bea@example.com', fullName: 'Bea Billing', defaultPassword: 'secret-pw' },
    })
  })

  it('lets the administrator create a team owned by an existing user', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/teams': { body: [] },
      'GET /api/v1/users': { body: userPage() },
      'POST /api/v1/teams': { status: 201, body: { id: 't-new', name: 'Billing' } },
    })
    renderApp('/teams', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Create team' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Team name'), 'Billing')
    await userEvent.click(within(dialog).getByLabelText('Existing user'))
    await userEvent.type(within(dialog).getByLabelText('Search users'), 'kim')
    await userEvent.click(await within(dialog).findByRole('button', { name: /Kim Lee/ }))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect((await screen.findAllByText('Team Billing created')).length).toBeGreaterThan(0)
    expect(requests.filter((r) => r.method === 'POST')).toHaveLength(1)
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({ name: 'Billing', ownerUserId: 'u-kim' })
    expect(requests.some((r) => r.url.includes('/api/v1/users') && r.url.includes('query=kim'))).toBe(true)
  })

  it('shows the server error when team creation fails', async () => {
    mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/teams': { body: [] },
      'POST /api/v1/teams': apiError(409, 'TEAM_ALREADY_EXISTS', 'A team with this name already exists'),
    })
    renderApp('/teams', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Create team' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Team name'), 'Payments')
    await userEvent.type(within(dialog).getByLabelText('Owner email'), 'x@example.com')
    await userEvent.type(within(dialog).getByLabelText('Owner full name'), 'X')
    await userEvent.type(within(dialog).getByLabelText('Initial password'), 'pw')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect(await within(dialog).findByRole('alert')).toHaveTextContent('A team with this name already exists')
  })

  it('shows an error state when teams cannot be loaded', async () => {
    mockApi({
      'GET /api/v1/me': { body: ownerMe },
      'GET /api/v1/teams': apiError(500, 'INTERNAL_ERROR', 'Unexpected server error'),
    })
    renderApp('/teams', { signedIn: true })

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load teams')
  })
})
