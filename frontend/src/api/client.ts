import createClient, { type Middleware } from 'openapi-fetch'
import type { components, paths } from './schema'

export type Schemas = components['schemas']

const CREDENTIALS_KEY = 'helloalert.credentials'

/** MVP auth: HTTP Basic credentials kept in sessionStorage (cleared when the tab closes). */
export const credentialStore = {
  get: (): string | null => sessionStorage.getItem(CREDENTIALS_KEY),
  set: (email: string, password: string) =>
    sessionStorage.setItem(CREDENTIALS_KEY, btoa(unescape(encodeURIComponent(`${email}:${password}`)))),
  clear: () => sessionStorage.removeItem(CREDENTIALS_KEY),
}

type UnauthorizedListener = () => void
const unauthorizedListeners = new Set<UnauthorizedListener>()
export function onUnauthorized(listener: UnauthorizedListener) {
  unauthorizedListeners.add(listener)
  return () => unauthorizedListeners.delete(listener)
}

export const authMiddleware: Middleware = {
  onRequest({ request }) {
    const token = credentialStore.get()
    if (token) request.headers.set('Authorization', `Basic ${token}`)
    return request
  },
  onResponse({ response }) {
    if (response.status === 401) unauthorizedListeners.forEach((listener) => listener())
    return response
  },
}

export const api = createClient<paths>({
  baseUrl: globalThis.location?.origin ?? '',
  // Resolve fetch lazily so tests can stub it after module load.
  fetch: (request) => globalThis.fetch(request),
})
api.use(authMiddleware)

/** Error thrown by [unwrap] carrying the backend's stable error code. */
export class ApiRequestError extends Error {
  readonly status: number
  readonly code: string
  readonly correlationId?: string

  constructor(status: number, code: string, message: string, correlationId?: string) {
    super(message)
    this.status = status
    this.code = code
    this.correlationId = correlationId
  }
}

/**
 * Converts an openapi-fetch result into data or a thrown [ApiRequestError]; use inside TanStack Query fns:
 * `queryFn: () => unwrap(api.GET('/api/v1/me'))`
 */
export async function unwrap<T>(
  promise: Promise<{ data?: T; error?: unknown; response: Response }>,
): Promise<T> {
  const { data, error, response } = await promise
  if (response.ok) return data as T
  const body = (error ?? {}) as Partial<Schemas['ApiError']>
  throw new ApiRequestError(
    response.status,
    body.code ?? `HTTP_${response.status}`,
    body.message ?? response.statusText ?? 'Request failed',
    body.correlationId,
  )
}
