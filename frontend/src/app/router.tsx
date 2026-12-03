import { createBrowserRouter, Navigate } from 'react-router'
import { LoginPage } from '@/auth/LoginPage'
import { RequireAuth } from '@/auth/RequireAuth'
import { AppLayout } from '@/components/layout/AppLayout'
import { features } from './features'

export const appRoutes = [
  { path: '/login', element: <LoginPage /> },
  {
    element: (
      <RequireAuth>
        <AppLayout />
      </RequireAuth>
    ),
    children: [
      { index: true, element: <Navigate to="/alerts" replace /> },
      ...features.flatMap((f) => f.routes),
    ],
  },
  { path: '*', element: <Navigate to="/" replace /> },
]

export const createAppRouter = () => createBrowserRouter(appRoutes)
