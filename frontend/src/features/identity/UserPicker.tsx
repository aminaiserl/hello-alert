import { useId, useState } from 'react'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { cn } from '@/lib/utils'
import { useUsers, type User } from './api'

/** Search active users (administrator only) and pick one. */
export function UserPicker({ value, onChange }: { value: User | null; onChange: (user: User) => void }) {
  const inputId = useId()
  const [query, setQuery] = useState('')
  const users = useUsers(query.trim(), 0, { enabled: query.trim().length > 0 })

  return (
    <div className="space-y-2">
      <Label htmlFor={inputId}>Search users</Label>
      <Input
        id={inputId}
        value={query}
        placeholder="Name or email"
        onChange={(e) => setQuery(e.target.value)}
      />
      {value && (
        <p className="text-sm">
          Selected: <span className="font-medium">{value.fullName}</span>{' '}
          <span className="text-muted-foreground">({value.email})</span>
        </p>
      )}
      {query.trim() && (
        <ul className="max-h-48 space-y-1 overflow-auto rounded-md border p-1">
          {users.data?.items.map((user) => (
            <li key={user.id}>
              <button
                type="button"
                aria-pressed={value?.id === user.id}
                onClick={() => onChange(user)}
                className={cn(
                  'w-full rounded px-2 py-1 text-left text-sm hover:bg-accent',
                  value?.id === user.id && 'bg-accent font-medium',
                )}
              >
                {user.fullName} <span className="text-muted-foreground">{user.email}</span>
              </button>
            </li>
          ))}
          {users.data?.items.length === 0 && (
            <li className="px-2 py-1 text-sm text-muted-foreground">No matching users</li>
          )}
          {users.isError && <li className="px-2 py-1 text-sm text-destructive">Could not search users</li>}
        </ul>
      )}
    </div>
  )
}
