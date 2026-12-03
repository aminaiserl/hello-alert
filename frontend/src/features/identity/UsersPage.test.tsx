import { configure, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { adminMe, mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { apiError, ownerMe, userPage, users } from './testData'

// Dialog-heavy flows are slow on loaded CI machines.
configure({ asyncUtilTimeout: 5000 })

describe('Users page', { timeout: 30_000 }, () => {
  it('is listed in the navigation for the administrator only', async () => {
    mockApi({ 'GET /api/v1/me': { body: ownerMe }, 'GET /api/v1/teams': { body: [] } })
    renderApp('/teams', { signedIn: true })

    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).getByRole('link', { name: 'Teams' })).toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Users' })).not.toBeInTheDocument()
  })

  it('tells non-administrators that the page is restricted', async () => {
    const { requests } = mockApi({ 'GET /api/v1/me': { body: ownerMe } })
    renderApp('/admin/users', { signedIn: true })

    expect(await screen.findByText('Only the instance administrator can manage users.')).toBeInTheDocument()
    expect(requests.some((r) => r.url.includes('/api/v1/users'))).toBe(false)
  })

  it('lists and searches users', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/users': (request) => ({
        body: userPage(new URL(request.url).searchParams.get('query') === 'kim' ? [users[0]] : users),
      }),
    })
    renderApp('/admin/users', { signedIn: true })

    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).getByRole('link', { name: 'Users' })).toBeInTheDocument()
    expect(await screen.findByText('Max Mustermann')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Search users'), 'kim')

    await waitFor(() => expect(screen.queryByText('Max Mustermann')).not.toBeInTheDocument())
    expect(screen.getByText('Kim Lee')).toBeInTheDocument()
    expect(requests.some((r) => new URL(r.url).searchParams.get('query') === 'kim')).toBe(true)
  })

  it('creates a user', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/users': { body: userPage() },
      'POST /api/v1/users': { status: 201, body: users[0] },
    })
    renderApp('/admin/users', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Create user' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Email'), 'kim@example.com')
    await userEvent.type(within(dialog).getByLabelText('Full name'), 'Kim Lee')
    await userEvent.type(within(dialog).getByLabelText('Initial password'), 'first-pw')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect(await screen.findByText('User Kim Lee created')).toBeInTheDocument()
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      email: 'kim@example.com',
      fullName: 'Kim Lee',
      initialPassword: 'first-pw',
    })
  })

  it('shows why creating a user failed', async () => {
    mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/users': { body: userPage() },
      'POST /api/v1/users': apiError(409, 'USER_ALREADY_EXISTS', 'An account with this email already exists'),
    })
    renderApp('/admin/users', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Create user' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Email'), 'kim@example.com')
    await userEvent.type(within(dialog).getByLabelText('Full name'), 'Kim Lee')
    await userEvent.type(within(dialog).getByLabelText('Initial password'), 'pw')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'An account with this email already exists',
    )
  })

  it('resets a password', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/users': { body: userPage() },
      'PUT /api/v1/users/u-kim/password': { status: 204 },
    })
    renderApp('/admin/users', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Reset password for Kim Lee' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('New password'), 'next-pw')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Reset password' }))

    expect(await screen.findByText('Password for Kim Lee reset')).toBeInTheDocument()
    const put = requests.find((r) => r.method === 'PUT')!
    expect(await put.json()).toEqual({ password: 'next-pw' })
  })

  it('deactivates a user and explains refusals', async () => {
    mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/users': { body: userPage() },
      'DELETE /api/v1/users/u-kim': { status: 204 },
      'DELETE /api/v1/users/u-max': apiError(
        409,
        'USER_OWNS_TEAMS',
        "Transfer ownership of the user's teams before deactivating them",
      ),
    })
    renderApp('/admin/users', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Deactivate Kim Lee' }))
    await userEvent.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Deactivate' }),
    )
    expect(await screen.findByText('Kim Lee deactivated')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Deactivate Max Mustermann' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Deactivate' }))
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Transfer ownership')
  })

  it('shows an error state when users cannot be loaded', async () => {
    mockApi({
      'GET /api/v1/me': { body: adminMe },
      'GET /api/v1/users': apiError(500, 'INTERNAL_ERROR', 'Unexpected server error'),
    })
    renderApp('/admin/users', { signedIn: true })

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load users')
  })
})
