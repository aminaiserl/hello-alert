import { act, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { mockApi } from '@/test/mockApi'
import { renderApp, renderWithProviders } from '@/test/render'
import { NOTIFICATION_POLL_MS } from './api'
import { NotificationBell } from './NotificationBell'
import { apiError, checkoutDetail, checkoutDown, notification, responderMe } from './testData'

const unread = notification()
const read = notification({
  id: '90000000-0000-0000-0000-000000000002',
  type: 'ALERT_REMINDER',
  title: 'Reminder: SEV2 Ledger: Ledger slow',
  readAt: '2026-12-04T10:30:00Z',
})

describe('NotificationBell', () => {
  afterEach(() => vi.useRealTimers())

  it('shows the unread count and lists notifications', async () => {
    mockApi({ 'GET /api/v1/notifications': { body: { unreadCount: 1, items: [unread, read] } } })
    renderWithProviders(<NotificationBell />)

    const bell = await screen.findByRole('button', { name: 'Notifications, 1 unread' })
    expect(bell).toHaveTextContent('1')
    await userEvent.click(bell)

    expect(await screen.findByText('SEV1 Checkout API: Checkout is down')).toBeInTheDocument()
    expect(screen.getByText('Reminder: SEV2 Ledger: Ledger slow')).toBeInTheDocument()
  })

  it('marks a notification read and opens its alert', async () => {
    const { requests } = mockApi({
      'GET /api/v1/me': { body: responderMe },
      'GET /api/v1/notifications': { body: { unreadCount: 1, items: [unread] } },
      [`POST /api/v1/notifications/${unread.id}/read`]: { status: 204 },
      [`GET /api/v1/alerts/${checkoutDown.id}`]: { body: checkoutDetail },
      'GET /api/v1/incidents': { body: [] },
    })
    const { router } = renderApp('/alerts', { signedIn: true })

    await userEvent.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }))
    await userEvent.click(await screen.findByRole('button', { name: /Checkout is down/ }))

    await waitFor(() => expect(router.state.location.pathname).toBe(`/alerts/${checkoutDown.id}`))
    expect(
      requests.some((r) => r.method === 'POST' && r.url.endsWith(`/notifications/${unread.id}/read`)),
    ).toBe(true)
  })

  it('marks everything read', async () => {
    const { requests } = mockApi({
      'GET /api/v1/notifications': { body: { unreadCount: 1, items: [unread] } },
      'POST /api/v1/notifications/read-all': { status: 204 },
    })
    renderWithProviders(<NotificationBell />)

    await userEvent.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Mark all read' }))

    await waitFor(() =>
      expect(requests.some((r) => r.method === 'POST' && r.url.endsWith('/read-all'))).toBe(true),
    )
  })

  it('polls for new notifications every 10 seconds', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    let unreadCount = 0
    mockApi({ 'GET /api/v1/notifications': () => ({ body: { unreadCount, items: [] } }) })
    renderWithProviders(<NotificationBell />)
    await screen.findByRole('button', { name: 'Notifications' })

    unreadCount = 3
    await act(() => vi.advanceTimersByTimeAsync(NOTIFICATION_POLL_MS))

    expect(await screen.findByRole('button', { name: 'Notifications, 3 unread' })).toBeInTheDocument()
  })

  it('says when notifications cannot be loaded', async () => {
    mockApi({ 'GET /api/v1/notifications': apiError(500, 'INTERNAL_ERROR') })
    renderWithProviders(<NotificationBell />)

    await userEvent.click(await screen.findByRole('button', { name: 'Notifications' }))

    expect(await screen.findByText('Could not load notifications.')).toBeInTheDocument()
  })
})
