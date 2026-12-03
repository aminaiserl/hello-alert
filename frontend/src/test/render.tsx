import { render } from '@testing-library/react'
import type { ReactElement } from 'react'
import { createMemoryRouter, RouterProvider, type RouteObject } from 'react-router'
import { credentialStore } from '@/api/client'
import { AppProviders, createQueryClient } from '@/app/providers'
import { appRoutes } from '@/app/router'

/** Renders the whole app at [path]. Pass `signedIn` to pre-store credentials (mock GET /api/v1/me yourself). */
export function renderApp(path: string, { signedIn = false } = {}) {
  if (signedIn) credentialStore.set('admin', 'admin')
  const router = createMemoryRouter(appRoutes as RouteObject[], { initialEntries: [path] })
  return {
    router,
    ...render(
      <AppProviders client={createQueryClient()}>
        <RouterProvider router={router} />
      </AppProviders>,
    ),
  }
}

/** Renders a single component with providers (query client, auth) and a memory router. */
export function renderWithProviders(ui: ReactElement, { path = '/', signedIn = true } = {}) {
  if (signedIn) credentialStore.set('admin', 'admin')
  const router = createMemoryRouter([{ path: '*', element: ui }], { initialEntries: [path] })
  return {
    router,
    ...render(
      <AppProviders client={createQueryClient()}>
        <RouterProvider router={router} />
      </AppProviders>,
    ),
  }
}
