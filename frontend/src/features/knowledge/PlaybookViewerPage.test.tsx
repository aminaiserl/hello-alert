import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import { apiError, ownerMe, paymentsServices, paymentsTeamId, responderMe, restartPlaybook } from './testData'

const playbookPath = `/playbooks/${restartPlaybook.id}`

function routes(me: object, extra: Record<string, Parameters<typeof mockApi>[0][string]> = {}) {
  return {
    'GET /api/v1/me': { body: me },
    'GET /api/v1/services': { body: paymentsServices },
    [`GET /api/v1/playbooks/${restartPlaybook.id}`]: { body: restartPlaybook },
    [`GET /api/v1/teams/${paymentsTeamId}/playbooks`]: { body: [] },
    ...extra,
  }
}

describe('PlaybookViewerPage', () => {
  it('renders the Markdown by section with highlighted command blocks', async () => {
    mockApi(routes(responderMe))
    const { container } = renderApp(playbookPath, { signedIn: true })

    expect(await screen.findByRole('heading', { level: 1, name: 'Restart checkout' })).toBeInTheDocument()
    expect(await screen.findByText('Checkout API')).toBeInTheDocument()
    expect(screen.getByText('payments').tagName).toBe('STRONG')
    expect(container.querySelector('section#s2')).toHaveTextContent('Restart the API')
    expect(container.querySelector('section#s3 table')).toHaveTextContent('health')

    const command = screen.getByRole('figure', { name: 'bash command' })
    expect(command).toHaveTextContent('kubectl rollout restart deploy/<deployment> -n {{namespace}}')
    expect(within(command).getByText('<deployment>').tagName).toBe('MARK')
    expect(within(command).getByText('{{namespace}}').tagName).toBe('MARK')
    expect(within(command).getByRole('button', { name: 'Copy command' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Edit' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Archive' })).not.toBeInTheDocument()
  })

  it('copies a command to the clipboard', async () => {
    mockApi(routes(responderMe))
    renderApp(playbookPath, { signedIn: true })
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Copy command' }))

    expect(await navigator.clipboard.readText()).toBe(
      'kubectl rollout restart deploy/<deployment> -n {{namespace}}',
    )
  })

  it('lets the owner archive the playbook after confirming', async () => {
    const { requests } = mockApi(
      routes(ownerMe, { [`POST /api/v1/playbooks/${restartPlaybook.id}/archive`]: { status: 204 } }),
    )
    const { router } = renderApp(playbookPath, { signedIn: true })

    expect(await screen.findByRole('link', { name: 'Edit' })).toHaveAttribute('href', `${playbookPath}/edit`)
    await userEvent.click(screen.getByRole('button', { name: 'Archive' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Archive' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/playbooks'))
    expect(requests.some((r) => r.method === 'POST' && r.url.endsWith('/archive'))).toBe(true)
  })

  it('shows an error for a missing playbook', async () => {
    mockApi(
      routes(responderMe, {
        [`GET /api/v1/playbooks/${restartPlaybook.id}`]: apiError(404, 'PLAYBOOK_NOT_FOUND'),
      }),
    )
    renderApp(playbookPath, { signedIn: true })

    expect(await screen.findByText('This playbook no longer exists.')).toBeInTheDocument()
  })
})
