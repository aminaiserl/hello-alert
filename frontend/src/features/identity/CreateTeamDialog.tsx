import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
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
import { Textarea } from '@/components/ui/textarea'
import { useCreateTeam, type User } from './api'
import { FormError } from './FormError'
import { UserPicker } from './UserPicker'

type OwnerMode = 'new' | 'existing'

export function CreateTeamDialog() {
  const [open, setOpen] = useState(false)
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [mode, setMode] = useState<OwnerMode>('new')
  const [owner, setOwner] = useState({ email: '', fullName: '', defaultPassword: '' })
  const [existing, setExisting] = useState<User | null>(null)
  const createTeam = useCreateTeam()

  function reset() {
    setName('')
    setDescription('')
    setMode('new')
    setOwner({ email: '', fullName: '', defaultPassword: '' })
    setExisting(null)
    createTeam.reset()
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    const base = { name, ...(description.trim() ? { description } : {}) }
    const body = mode === 'new' ? { ...base, owner } : { ...base, ownerUserId: existing?.id }
    createTeam.mutate(body, {
      onSuccess: (team) => {
        toast.success(`Team ${team.name} created`)
        setOpen(false)
        reset()
      },
    })
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (!next) reset()
      }}
    >
      <DialogTrigger asChild>
        <Button>Create team</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>Create team</DialogTitle>
            <DialogDescription>The owner manages the team's members, services and on-call.</DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="team-name">Team name</Label>
            <Input id="team-name" value={name} onChange={(e) => setName(e.target.value)} required />
          </div>
          <div className="space-y-2">
            <Label htmlFor="team-description">Description</Label>
            <Textarea
              id="team-description"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>
          <fieldset className="space-y-2">
            <legend className="text-sm font-medium">Owner</legend>
            <div className="flex gap-4 text-sm">
              <label className="flex items-center gap-2">
                <input
                  type="radio"
                  name="owner-mode"
                  checked={mode === 'new'}
                  onChange={() => setMode('new')}
                />
                New user
              </label>
              <label className="flex items-center gap-2">
                <input
                  type="radio"
                  name="owner-mode"
                  checked={mode === 'existing'}
                  onChange={() => setMode('existing')}
                />
                Existing user
              </label>
            </div>
          </fieldset>
          {mode === 'new' ? (
            <div className="space-y-3">
              <div className="space-y-2">
                <Label htmlFor="owner-email">Owner email</Label>
                <Input
                  id="owner-email"
                  type="email"
                  value={owner.email}
                  onChange={(e) => setOwner({ ...owner, email: e.target.value })}
                  required
                />
              </div>
              <div className="space-y-2">
                <Label htmlFor="owner-name">Owner full name</Label>
                <Input
                  id="owner-name"
                  value={owner.fullName}
                  onChange={(e) => setOwner({ ...owner, fullName: e.target.value })}
                  required
                />
              </div>
              <div className="space-y-2">
                <Label htmlFor="owner-password">Initial password</Label>
                <Input
                  id="owner-password"
                  type="password"
                  autoComplete="new-password"
                  value={owner.defaultPassword}
                  onChange={(e) => setOwner({ ...owner, defaultPassword: e.target.value })}
                  required
                />
              </div>
            </div>
          ) : (
            <UserPicker value={existing} onChange={setExisting} />
          )}
          <FormError error={createTeam.error} />
          <DialogFooter>
            <Button
              type="submit"
              disabled={createTeam.isPending || (mode === 'existing' && existing === null)}
            >
              Create
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
