import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp } from '@/test/render'
import {
  apiError,
  checkout,
  ledger,
  ownerMe,
  paymentsServices,
  paymentsTeamId,
  restartPlaybook,
} from './testData'

function routes(extra: Record<string, Parameters<typeof mockApi>[0][string]> = {}) {
  return {
    'GET /api/v1/me': { body: ownerMe },
    'GET /api/v1/services': { body: paymentsServices },
    [`GET /api/v1/playbooks/${restartPlaybook.id}`]: { body: restartPlaybook },
    ...extra,
  }
}

describe('PlaybookEditorPage', () => {
  it('creates a playbook with service tags after previewing it', async () => {
    const { requests } = mockApi(
      routes({ [`POST /api/v1/teams/${paymentsTeamId}/playbooks`]: { status: 201, body: restartPlaybook } }),
    )
    const { router } = renderApp(`/playbooks/new?teamId=${paymentsTeamId}`, { signedIn: true })

    await userEvent.type(await screen.findByLabelText('Title'), 'Restart checkout')
    await userEvent.click(await screen.findByRole('checkbox', { name: 'Checkout API' }))
    await userEvent.type(screen.getByLabelText('Markdown'), '# Steps{Enter}Run **it**')
    await userEvent.click(screen.getByRole('tab', { name: 'Preview' }))
    expect(await screen.findByRole('heading', { name: 'Steps' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Create playbook' }))

    await waitFor(() => expect(router.state.location.pathname).toBe(`/playbooks/${restartPlaybook.id}`))
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      title: 'Restart checkout',
      markdown: '# Steps\nRun **it**',
      serviceIds: [checkout.id],
    })
  })

  it('fills the editor from an uploaded Markdown file', async () => {
    mockApi(routes())
    renderApp(`/playbooks/new?teamId=${paymentsTeamId}`, { signedIn: true })
    const file = new File(['# Disk full\n\n```bash\ndf -h\n```\n'], 'disk.md', { type: 'text/markdown' })

    await userEvent.upload(await screen.findByLabelText('Upload a .md file'), file)

    await waitFor(() =>
      expect(screen.getByLabelText('Markdown')).toHaveValue('# Disk full\n\n```bash\ndf -h\n```\n'),
    )
    expect(screen.getByLabelText('Title')).toHaveValue('Disk full')
  })

  it('rejects files over 1 MB', async () => {
    mockApi(routes())
    renderApp(`/playbooks/new?teamId=${paymentsTeamId}`, { signedIn: true })
    const file = new File(['a'.repeat(1_048_577)], 'big.md', { type: 'text/markdown' })

    await userEvent.upload(await screen.findByLabelText('Upload a .md file'), file)

    expect(await screen.findByRole('alert')).toHaveTextContent('larger than 1 MB')
    expect(screen.getByLabelText('Markdown')).toHaveValue('')
  })

  it('shows why the playbook could not be saved', async () => {
    mockApi(
      routes({
        [`POST /api/v1/teams/${paymentsTeamId}/playbooks`]: apiError(
          400,
          'INVALID_PLAYBOOK',
          'A playbook needs Markdown content',
        ),
      }),
    )
    renderApp(`/playbooks/new?teamId=${paymentsTeamId}`, { signedIn: true })

    await userEvent.type(await screen.findByLabelText('Title'), 'Empty')
    await userEvent.click(screen.getByRole('button', { name: 'Create playbook' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('A playbook needs Markdown content')
  })

  it('edits an existing playbook', async () => {
    const { requests } = mockApi(
      routes({
        [`PUT /api/v1/playbooks/${restartPlaybook.id}`]: {
          body: { ...restartPlaybook, title: 'Restart v2' },
        },
      }),
    )
    const { router } = renderApp(`/playbooks/${restartPlaybook.id}/edit`, { signedIn: true })

    const title = await screen.findByLabelText('Title')
    await waitFor(() => expect(title).toHaveValue('Restart checkout'))
    expect(screen.getByRole('checkbox', { name: 'Checkout API' })).toBeChecked()
    await userEvent.clear(title)
    await userEvent.type(title, 'Restart v2')
    await userEvent.click(screen.getByRole('checkbox', { name: 'Ledger' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }))

    await waitFor(() => expect(router.state.location.pathname).toBe(`/playbooks/${restartPlaybook.id}`))
    const put = requests.find((r) => r.method === 'PUT')!
    expect(await put.json()).toEqual({
      title: 'Restart v2',
      markdown: restartPlaybook.markdown,
      serviceIds: [checkout.id, ledger.id],
    })
  })
})
