import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, type ReactNode } from 'react'
import { api, credentialStore, onUnauthorized, unwrap, type Schemas } from '@/api/client'

export type Me = Schemas['MeResponse']

interface AuthContextValue {
  me: Me | null
  isLoading: boolean
  login: (email: string, password: string) => Promise<void>
  logout: () => void
}

const AuthContext = createContext<AuthContextValue | null>(null)
export const meQueryKey = ['me'] as const

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const meQuery = useQuery({
    queryKey: meQueryKey,
    queryFn: () => unwrap(api.GET('/api/v1/me')),
    enabled: credentialStore.get() !== null,
    retry: false,
    staleTime: 60_000,
  })

  const logout = useCallback(() => {
    credentialStore.clear()
    queryClient.clear()
  }, [queryClient])

  useEffect(() => onUnauthorized(logout) as unknown as () => void, [logout])

  const login = useCallback(
    async (email: string, password: string) => {
      credentialStore.set(email, password)
      try {
        const me = await unwrap(api.GET('/api/v1/me'))
        queryClient.setQueryData(meQueryKey, me)
      } catch (error) {
        credentialStore.clear()
        throw error
      }
    },
    [queryClient],
  )

  const value = useMemo<AuthContextValue>(
    () => ({
      me: credentialStore.get() ? (meQuery.data ?? null) : null,
      isLoading: credentialStore.get() !== null && meQuery.isPending,
      login,
      logout,
    }),
    [meQuery.data, meQuery.isPending, login, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (!context) throw new Error('useAuth must be used inside <AuthProvider>')
  return context
}

/** The signed-in user; only call below <RequireAuth>. */
export function useMe(): Me {
  const { me } = useAuth()
  if (!me) throw new Error('useMe called without an authenticated user')
  return me
}
