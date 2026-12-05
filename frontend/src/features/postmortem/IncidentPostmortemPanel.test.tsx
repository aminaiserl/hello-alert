import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderWithProviders } from '@/test/render'
import { IncidentPostmortemPanel } from './index'
import {
  apiError,
  approved,
  draft,
  incidentId,
  paymentsMembers,
  paymentsTeamId,
  postmortem,
  responderMe,
} from './testData'

type Routes = Parameters<typeof mockApi>[0]
const base = `/api/v1/incidents/${incidentId}/postmortem`

function routes(extra: Routes = {}): Routes {
  return {
    'GET /api/v1/me': { body: responderMe },
    [`GET ${base}`]: { body: draft },
    [`GET /api/v1/teams/${paymentsTeamId}`]: {
      body: { id: paymentsTeamId, name: 'Payments', members: paymentsMembers },
    },
    ...extra,
  }
}

function renderPanel() {
  return renderWithProviders(<IncidentPostmortemPanel incidentId={incidentId} teamId={paymentsTeamId} />)
}

describe('IncidentPostmortemPanel', () => {
  it('shows the draft sections with AI and Human badges', async () => {
    mockApi(routes())
    renderPanel()

    const rootCause = await screen.findByRole('region', { name: 'Root cause' })
    // Markdown is rendered by a lazily loaded component.
    expect(await within(rootCause).findByText('Expired certificate')).toBeInTheDocument()
    expect(within(rootCause).getByText('Human')).toBeInTheDocument()
    const summary = screen.getByRole('region', { name: 'Summary' })
    expect(within(summary).getByText('AI')).toBeInTheDocument()
    expect(
      within(screen.getByRole('region', { name: 'Customer impact' })).getByText('Not written yet.'),
    ).toBeInTheDocument()
    expect(
      within(screen.getByRole('region', { name: 'Follow-ups' })).getByText(/Automate renewal/),
    ).toBeInTheDocument()
    expect(
      await within(screen.getByRole('region', { name: 'Follow-ups' })).findByText(/Rita Responder/),
    ).toBeInTheDocument()
    expect(screen.getByText('Draft · version 3')).toBeInTheDocument()
  })

  it('edits a section with the version it was loaded at', async () => {
    const edited = postmortem({
      version: 4,
      sections: draft.sections.map((s) =>
        s.key === 'summary'
          ? { ...s, content: 'Checkout failed for 25 minutes.', source: 'HUMAN' as const }
          : s,
      ),
    })
    const { requests } = mockApi(routes({ [`PUT ${base}/sections/summary`]: { body: edited } }))
    renderPanel()

    const summary = await screen.findByRole('region', { name: 'Summary' })
    await userEvent.click(within(summary).getByRole('button', { name: 'Edit Summary' }))
    const textarea = within(summary).getByLabelText('Summary text')
    await userEvent.clear(textarea)
    await userEvent.type(textarea, 'Checkout failed for 25 minutes.')
    await userEvent.click(within(summary).getByRole('button', { name: 'Save' }))

    expect(await within(summary).findByText('Checkout failed for 25 minutes.')).toBeInTheDocument()
    expect(within(summary).getByText('Human')).toBeInTheDocument()
    const put = requests.find((r) => r.method === 'PUT')!
    expect(await put.json()).toEqual({ version: 3, content: 'Checkout failed for 25 minutes.' })
  })

  it('edits follow-up items with owners', async () => {
    const { requests } = mockApi(routes({ [`PUT ${base}/sections/followUps`]: { body: draft } }))
    renderPanel()

    const followUps = await screen.findByRole('region', { name: 'Follow-ups' })
    await userEvent.click(within(followUps).getByRole('button', { name: 'Edit Follow-ups' }))
    await userEvent.click(within(followUps).getByRole('button', { name: 'Add item' }))
    await userEvent.type(within(followUps).getByLabelText('Follow-up 2'), 'Add a canary stage')
    await userEvent.selectOptions(within(followUps).getByLabelText('Owner of follow-up 2'), 'Olive Owner')
    await userEvent.click(within(followUps).getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true))
    expect(await requests.find((r) => r.method === 'PUT')!.json()).toEqual({
      version: 3,
      items: [
        { text: 'Automate renewal', ownerId: paymentsMembers[0].userId },
        { text: 'Add a canary stage', ownerId: paymentsMembers[1].userId },
      ],
    })
  })

  it('shows a conflict banner on a stale write and reloads the draft', async () => {
    let current = draft
    const { requests } = mockApi(
      routes({
        [`GET ${base}`]: () => ({ body: current }),
        [`PUT ${base}/sections/summary`]: () => {
          current = postmortem({ version: 5 })
          return apiError(409, 'POSTMORTEM_VERSION_CONFLICT')
        },
      }),
    )
    renderPanel()

    const summary = await screen.findByRole('region', { name: 'Summary' })
    await userEvent.click(within(summary).getByRole('button', { name: 'Edit Summary' }))
    await userEvent.type(within(summary).getByLabelText('Summary text'), ' More.')
    await userEvent.click(within(summary).getByRole('button', { name: 'Save' }))

    const banner = await screen.findByRole('alert')
    expect(within(banner).getByText('Someone changed this postmortem in the meantime.')).toBeInTheDocument()
    await userEvent.click(within(banner).getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText('Draft · version 5')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Summary text')).not.toBeInTheDocument()
    expect(
      requests.filter((r) => r.method === 'GET' && r.url.endsWith('/postmortem')).length,
    ).toBeGreaterThan(1)
  })

  it('shows who approved and who is still needed, and approves at the current version', async () => {
    const afterRita = postmortem({
      approval: {
        ...draft.approval,
        nextStep: 'OWNER',
        canApprove: false,
        approvals: [
          {
            ...draft.approval.eligibleResponders[0],
            step: 'RESPONDER',
            version: 3,
            approvedAt: '2026-12-04T12:00:00Z',
          },
        ],
      },
    })
    const { requests } = mockApi(routes({ [`POST ${base}/approvals`]: { body: afterRita } }))
    renderPanel()

    const approval = await screen.findByRole('region', { name: 'Approval' })
    expect(within(approval).getByText(/Needed next: an incident responder/)).toBeInTheDocument()
    expect(within(approval).getByText(/Rita Responder/)).toBeInTheDocument()
    await userEvent.click(within(approval).getByRole('button', { name: 'Approve version 3' }))

    expect(await within(approval).findByText(/Needed next: the team owner, Olive Owner/)).toBeInTheDocument()
    expect(within(approval).getByText(/Rita Responder approved as incident responder/)).toBeInTheDocument()
    expect(within(approval).queryByRole('button', { name: /Approve/ })).not.toBeInTheDocument()
    expect(await requests.find((r) => r.method === 'POST')!.json()).toEqual({ version: 3 })
  })

  it('locks an approved postmortem', async () => {
    mockApi(routes({ [`GET ${base}`]: { body: approved } }))
    renderPanel()

    expect(await screen.findByText(/Approved · version 3/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^Edit/ })).not.toBeInTheDocument()
    const approval = screen.getByRole('region', { name: 'Approval' })
    expect(within(approval).getByText(/Olive Owner approved as team owner/)).toBeInTheDocument()
  })

  it('explains a single-approver postmortem', async () => {
    mockApi(
      routes({
        [`GET ${base}`]: {
          body: postmortem({
            approval: {
              ...draft.approval,
              nextStep: 'OWNER',
              canApprove: false,
              soleApproverReason: 'COMMANDER_IS_OWNER',
            },
          }),
        },
      }),
    )
    renderPanel()

    expect(
      await screen.findByText(
        /The team owner's approval alone finalizes it because the owner commands the incident/,
      ),
    ).toBeInTheDocument()
  })

  it('shows why an approval failed', async () => {
    mockApi(routes({ [`POST ${base}/approvals`]: apiError(403, 'NOT_AN_INCIDENT_RESPONDER') }))
    renderPanel()

    await userEvent.click(await screen.findByRole('button', { name: 'Approve version 3' }))

    expect(
      await screen.findByText(
        'Only an incident responder (a team member who worked on the incident) can approve first.',
      ),
    ).toBeInTheDocument()
  })

  it('says when the assistant could not update the draft', async () => {
    mockApi(routes({ [`GET ${base}`]: { body: postmortem({ aiUnavailable: true }) } }))
    renderPanel()

    expect(await screen.findByText(/The assistant is unavailable/)).toBeInTheDocument()
  })

  it('exports the draft as Markdown', async () => {
    const { requests } = mockApi(routes({ [`GET ${base}.md`]: { body: '# INC-42' } }))
    renderPanel()

    await userEvent.click(await screen.findByRole('button', { name: 'Export Markdown' }))

    await waitFor(() => expect(requests.some((r) => r.url.endsWith('/postmortem.md'))).toBe(true))
    expect(requests.find((r) => r.url.endsWith('/postmortem.md'))!.headers.get('Authorization')).toMatch(
      /^Basic /,
    )
  })

  it('shows a placeholder when the draft cannot be loaded', async () => {
    mockApi(routes({ [`GET ${base}`]: apiError(404, 'NOT_FOUND') }))
    renderPanel()

    expect(await screen.findByText('Postmortem draft is not available yet.')).toBeInTheDocument()
  })
})
