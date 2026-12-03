import type { Schemas } from '@/api/client'

export const roleLabel = (role: Schemas['TeamRole'] | null | undefined) =>
  role === 'OWNER' ? 'Owner' : role === 'RESPONDER' ? 'Responder' : '—'
