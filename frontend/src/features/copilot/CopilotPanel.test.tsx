import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderWithProviders } from '@/test/render'
import { CopilotPanel } from './CopilotPanel'
import { base, fallbackSet, incidentId, olderSet, playbookId, step, suggestionSet, teamId } from './testData'

type Routes = Parameters<typeof mockApi>[0]

function renderPanel(routes: Routes) {
  const api = mockApi(routes)
  renderWithProviders(<CopilotPanel incidentId={incidentId} teamId={teamId} />)
  return api
}

describe('CopilotPanel', () => {
  it('suggests next steps and shows them as cards', async () => {
    let history: unknown[] = []
    const { requests } = renderPanel({
      [`GET ${base}/suggestions`]: () => ({ body: history }),
      [`POST ${base}/suggestions`]: () => {
        history = [suggestionSet()]
        return { status: 201, body: suggestionSet() }
      },
    })

    await userEvent.click(await screen.findByRole('button', { name: 'Suggest next steps' }))

    const card = await screen.findByRole('article', { name: 'Step 1: Restart the API' })
    expect(within(card).getByText('High confidence')).toBeInTheDocument()
    expect(within(card).getByText('Pods crash-loop after the deploy')).toBeInTheDocument()
    expect(within(card).getByText(/Pods become ready/)).toBeInTheDocument()
    const placeholder = within(card).getByText('<namespace>')
    expect(placeholder.tagName).toBe('MARK')
    expect(within(card).getByText(/rollout restart deploy\/api/)).toBeInTheDocument()
    expect(within(card).getByRole('link', { name: 'Checkout runbook › Restart the API' })).toHaveAttribute(
      'href',
      `/playbooks/${playbookId}#s2`,
    )
    expect(within(card).getByText(/Unknown: namespace/)).toBeInTheDocument()
    const sectionOnly = screen.getByRole('article', { name: 'Step 2: Escalate' })
    expect(within(sectionOnly).queryByRole('button', { name: 'Copy command' })).not.toBeInTheDocument()
    expect(requests.filter((r) => r.method === 'POST')).toHaveLength(1)
  })

  it('copies the rendered command', async () => {
    const user = userEvent.setup()
    renderPanel({ [`GET ${base}/suggestions`]: { body: [suggestionSet()] } })

    const card = await screen.findByRole('article', { name: 'Step 1: Restart the API' })
    await user.click(within(card).getByRole('button', { name: 'Copy command' }))

    expect(await navigator.clipboard.readText()).toBe('kubectl -n <namespace> rollout restart deploy/api')
  })

  it('shows the fallback notice', async () => {
    renderPanel({ [`GET ${base}/suggestions`]: { body: [fallbackSet] } })

    expect(await screen.findByText(/The AI model is unavailable/)).toBeInTheDocument()
    expect(screen.getByText('Low confidence')).toBeInTheDocument()
  })

  it('records a failed step with pasted output and a note, then refreshes', async () => {
    let recorded = false
    const done = suggestionSet({
      steps: [
        step({
          outcome: {
            outcome: 'FAILED',
            note: 'No RBAC',
            output: 'Error from server (Forbidden)',
            recordedBy: { userId: 'u', fullName: 'Rita Responder' },
            recordedAt: '2026-12-05T09:05:00Z',
          },
        }),
      ],
    })
    const { requests } = renderPanel({
      [`GET ${base}/suggestions`]: () => ({ body: [recorded ? done : suggestionSet()] }),
      [`POST ${base}/steps/d0000000-0000-0000-0000-000000000001/outcome`]: () => {
        recorded = true
        return { body: done.steps[0] }
      },
    })

    const card = await screen.findByRole('article', { name: 'Step 1: Restart the API' })
    await userEvent.click(within(card).getByRole('button', { name: 'Failed' }))
    const dialog = await screen.findByRole('dialog')
    await userEvent.type(within(dialog).getByLabelText('Output (optional)'), 'Error from server (Forbidden)')
    await userEvent.type(within(dialog).getByLabelText('Note (optional)'), 'No RBAC')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save outcome' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const post = requests.find((r) => r.method === 'POST')!
    expect(await post.json()).toEqual({
      outcome: 'FAILED',
      output: 'Error from server (Forbidden)',
      note: 'No RBAC',
    })
    const updated = await screen.findByRole('article', { name: 'Step 1: Restart the API' })
    expect(await within(updated).findByText('Failed by Rita Responder')).toBeInTheDocument()
    expect(within(updated).queryByRole('button', { name: 'Skip' })).not.toBeInTheDocument()
  })

  it('skips a step without asking for output', async () => {
    const { requests } = renderPanel({
      [`GET ${base}/suggestions`]: { body: [suggestionSet()] },
      [`POST ${base}/steps/d0000000-0000-0000-0000-000000000001/outcome`]: { body: step() },
    })

    const card = await screen.findByRole('article', { name: 'Step 1: Restart the API' })
    await userEvent.click(within(card).getByRole('button', { name: 'Skip' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).queryByLabelText('Output (optional)')).not.toBeInTheDocument()
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save outcome' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'POST')).toBe(true))
    expect(await requests.find((r) => r.method === 'POST')!.json()).toEqual({ outcome: 'SKIPPED' })
  })

  it('shows earlier suggestion sets with their outcomes', async () => {
    renderPanel({ [`GET ${base}/suggestions`]: { body: [suggestionSet(), olderSet] } })

    const earlier = await screen.findByRole('region', { name: 'Earlier suggestions' })
    expect(within(earlier).getByText('Check the database')).toBeInTheDocument()
    expect(within(earlier).getByText('Failed')).toBeInTheDocument()
  })

  it('shows why suggesting failed', async () => {
    renderPanel({
      [`GET ${base}/suggestions`]: { body: [] },
      [`POST ${base}/suggestions`]: {
        status: 409,
        body: { code: 'INCIDENT_CLOSED', message: 'closed', correlationId: 'c' },
      },
    })

    await userEvent.click(await screen.findByRole('button', { name: 'Suggest next steps' }))

    expect(
      await screen.findByText('The incident is closed, so the copilot is read-only.'),
    ).toBeInTheDocument()
  })

  it('shows an error when the history cannot be loaded', async () => {
    renderPanel({
      [`GET ${base}/suggestions`]: {
        status: 500,
        body: { code: 'INTERNAL_ERROR', message: 'x', correlationId: 'c' },
      },
    })

    expect(await screen.findByText('Something went wrong. Please try again.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Suggest next steps' })).toBeInTheDocument()
  })
})
