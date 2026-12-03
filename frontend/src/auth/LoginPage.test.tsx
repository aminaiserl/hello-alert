import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { adminMe, mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'

describe('sign-in', () => {
  it('redirects anonymous users to the sign-in page', async () => {
    mockApi({})
    renderApp('/alerts')
    expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument()
  })

  it('signs in with basic credentials and shows the app shell', async () => {
    const { requests } = mockApi({ 'GET /api/v1/me': { body: adminMe } })
    renderApp('/login')

    await userEvent.type(screen.getByLabelText('Email'), 'admin')
    await userEvent.type(screen.getByLabelText('Password'), 'admin')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByText('Instance Administrator')).toBeInTheDocument()
    expect(requests.at(-1)?.headers.get('Authorization')).toBe(`Basic ${btoa('admin:admin')}`)
  })

  it('shows an error for wrong credentials', async () => {
    mockApi({
      'GET /api/v1/me': { status: 401, body: { code: 'UNAUTHENTICATED', message: 'x', correlationId: 'c' } },
    })
    renderApp('/login')

    await userEvent.type(screen.getByLabelText('Email'), 'admin')
    await userEvent.type(screen.getByLabelText('Password'), 'nope')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Invalid email or password'))
  })
})
