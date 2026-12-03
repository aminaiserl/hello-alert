import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import { useMe } from '@/auth/AuthProvider'
import { PageHeader } from '@/components/layout/PageHeader'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import {
  USERS_PAGE_SIZE,
  useCreateUser,
  useDeactivateUser,
  useResetPassword,
  useUsers,
  type User,
} from './api'
import { ErrorState, FormError } from './FormError'

export function UsersPage() {
  const me = useMe()
  if (!me.isAdmin) {
    return (
      <div>
        <PageHeader title="Users" />
        <p className="text-sm text-muted-foreground">Only the instance administrator can manage users.</p>
      </div>
    )
  }
  return <UserAdministration />
}

type PendingAction = { kind: 'reset' | 'deactivate'; user: User }

function UserAdministration() {
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [pending, setPending] = useState<PendingAction | null>(null)
  const users = useUsers(query.trim(), page)
  const lastPage = users.data ? Math.max(0, Math.ceil(users.data.total / USERS_PAGE_SIZE) - 1) : 0

  return (
    <div>
      <PageHeader
        title="Users"
        description="Local accounts of this instance"
        actions={<CreateUserDialog />}
      />
      <div className="mb-4 max-w-sm space-y-2">
        <Label htmlFor="user-search">Search users</Label>
        <Input
          id="user-search"
          placeholder="Name or email"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value)
            setPage(0)
          }}
        />
      </div>
      {users.isPending && <Skeleton className="h-24 w-full" />}
      {users.isError && <ErrorState title="Could not load users" error={users.error} />}
      {users.data && (
        <>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Name</TableHead>
                <TableHead>Email</TableHead>
                <TableHead className="w-0" />
              </TableRow>
            </TableHeader>
            <TableBody>
              {users.data.items.map((user) => (
                <TableRow key={user.id}>
                  <TableCell className="font-medium">
                    {user.fullName}
                    {user.isAdmin && (
                      <span className="ml-2 text-xs text-muted-foreground">Administrator</span>
                    )}
                  </TableCell>
                  <TableCell>{user.email}</TableCell>
                  <TableCell className="whitespace-nowrap">
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Reset password for ${user.fullName}`}
                      onClick={() => setPending({ kind: 'reset', user })}
                    >
                      Reset password
                    </Button>
                    {!user.isAdmin && (
                      <Button
                        variant="ghost"
                        size="sm"
                        aria-label={`Deactivate ${user.fullName}`}
                        onClick={() => setPending({ kind: 'deactivate', user })}
                      >
                        Deactivate
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          {users.data.items.length === 0 && (
            <p className="mt-4 text-sm text-muted-foreground">No users found.</p>
          )}
          <div className="mt-4 flex items-center justify-between text-sm text-muted-foreground">
            <span>{users.data.total} users</span>
            <div className="flex gap-2">
              <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Previous
              </Button>
              <Button
                variant="outline"
                size="sm"
                disabled={page >= lastPage}
                onClick={() => setPage(page + 1)}
              >
                Next
              </Button>
            </div>
          </div>
        </>
      )}
      {pending?.kind === 'reset' && (
        <ResetPasswordDialog user={pending.user} onClose={() => setPending(null)} />
      )}
      {pending?.kind === 'deactivate' && (
        <DeactivateDialog user={pending.user} onClose={() => setPending(null)} />
      )}
    </div>
  )
}

function CreateUserDialog() {
  const [open, setOpen] = useState(false)
  const [form, setForm] = useState({ email: '', fullName: '', initialPassword: '' })
  const createUser = useCreateUser()

  function onOpenChange(next: boolean) {
    setOpen(next)
    if (!next) {
      setForm({ email: '', fullName: '', initialPassword: '' })
      createUser.reset()
    }
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    createUser.mutate(form, {
      onSuccess: (user) => {
        toast.success(`User ${user.fullName} created`)
        onOpenChange(false)
      },
    })
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogTrigger asChild>
        <Button>Create user</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>Create user</DialogTitle>
            <DialogDescription>
              Share the initial password with the person through a safe channel.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="new-user-email">Email</Label>
            <Input
              id="new-user-email"
              type="email"
              value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })}
              required
            />
          </div>
          <div className="space-y-2">
            <Label htmlFor="new-user-name">Full name</Label>
            <Input
              id="new-user-name"
              value={form.fullName}
              onChange={(e) => setForm({ ...form, fullName: e.target.value })}
              required
            />
          </div>
          <div className="space-y-2">
            <Label htmlFor="new-user-password">Initial password</Label>
            <Input
              id="new-user-password"
              type="password"
              autoComplete="new-password"
              value={form.initialPassword}
              onChange={(e) => setForm({ ...form, initialPassword: e.target.value })}
              required
            />
          </div>
          <FormError error={createUser.error} />
          <DialogFooter>
            <Button type="submit" disabled={createUser.isPending}>
              Create
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}

function ResetPasswordDialog({ user, onClose }: { user: User; onClose: () => void }) {
  const [password, setPassword] = useState('')
  const resetPassword = useResetPassword()

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    resetPassword.mutate(
      { userId: user.id, password },
      {
        onSuccess: () => {
          toast.success(`Password for ${user.fullName} reset`)
          onClose()
        },
      },
    )
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>Reset password for {user.fullName}</DialogTitle>
            <DialogDescription>{user.email}</DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="reset-password">New password</Label>
            <Input
              id="reset-password"
              type="password"
              autoComplete="new-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </div>
          <FormError error={resetPassword.error} />
          <DialogFooter>
            <Button type="submit" disabled={resetPassword.isPending}>
              Reset password
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}

function DeactivateDialog({ user, onClose }: { user: User; onClose: () => void }) {
  const deactivate = useDeactivateUser()

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Deactivate {user.fullName}?</DialogTitle>
          <DialogDescription>
            They can no longer sign in and are removed from all teams. Team owners must hand over ownership
            first.
          </DialogDescription>
        </DialogHeader>
        <FormError error={deactivate.error} />
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="destructive"
            disabled={deactivate.isPending}
            onClick={() =>
              deactivate.mutate(user.id, {
                onSuccess: () => {
                  toast.success(`${user.fullName} deactivated`)
                  onClose()
                },
              })
            }
          >
            Deactivate
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
