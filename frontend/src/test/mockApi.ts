import { vi } from 'vitest'

export type MockResponse = { status?: number; body?: unknown } | ((request: Request) => MockResponse)

/**
 * Stubs global fetch. Keys are "METHOD /path" (query string ignored), e.g. 'GET /api/v1/me'.
 * Unmatched requests return 404 and are recorded in `unmatched`. Returns the list of received requests.
 */
export function mockApi(routes: Record<string, MockResponse>) {
  const requests: Request[] = []
  const unmatched: string[] = []
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const request =
      input instanceof Request ? input : new Request(new URL(String(input), 'http://localhost'), init)
    requests.push(request)
    const key = `${request.method} ${new URL(request.url, 'http://localhost').pathname}`
    let handler = routes[key]
    if (!handler) {
      unmatched.push(key)
      return new Response(JSON.stringify({ code: 'NOT_FOUND', message: key, correlationId: 'test' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      })
    }
    while (typeof handler === 'function') handler = handler(request)
    const status = handler.status ?? 200
    return new Response(status === 204 ? null : JSON.stringify(handler.body ?? {}), {
      status,
      headers: { 'Content-Type': 'application/json' },
    })
  })
  vi.stubGlobal('fetch', fetchMock)
  return { requests, unmatched, fetchMock }
}

export const adminMe = {
  id: '00000000-0000-0000-0000-000000000001',
  email: 'admin',
  fullName: 'Instance Administrator',
  isAdmin: true,
  teams: [],
}
