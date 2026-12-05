import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import {
  serviceErrorMessage,
  useArchiveService,
  useCreateService,
  useReassignService,
  useUpdateService,
  type Service,
} from './api'

export interface TeamOption {
  teamId: string
  teamName: string
}

export const nativeSelectClass =
  'h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm shadow-xs outline-none focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50 dark:bg-input/30'

function ErrorAlert({ error }: { error: unknown }) {
  if (!error) return null
  return (
    <Alert variant="destructive">
      <AlertDescription>{serviceErrorMessage(error)}</AlertDescription>
    </Alert>
  )
}

/** Create (no [service]) or edit (with [service]) a service. [teams] are the teams the user may create services for. */
export function ServiceFormDialog({
  open,
  onOpenChange,
  service,
  teams,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  service?: Service
  teams: TeamOption[]
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        {open && <ServiceForm service={service} teams={teams} onDone={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  )
}

function ServiceForm({
  service,
  teams,
  onDone,
}: {
  service?: Service
  teams: TeamOption[]
  onDone: () => void
}) {
  const [name, setName] = useState(service?.name ?? '')
  const [description, setDescription] = useState(service?.description ?? '')
  const [runbookUrl, setRunbookUrl] = useState(service?.runbookUrl ?? '')
  const [pickedTeamId, setTeamId] = useState('')
  const teamId = teams.some((t) => t.teamId === pickedTeamId) ? pickedTeamId : (teams[0]?.teamId ?? '')
  const create = useCreateService()
  const update = useUpdateService()
  const mutation = service ? update : create

  async function submit(event: FormEvent) {
    event.preventDefault()
    try {
      if (service) {
        await update.mutateAsync({ serviceId: service.id, body: { name, description, runbookUrl } })
        toast.success('Service updated')
      } else {
        await create.mutateAsync({
          teamId,
          body: { name, description, runbookUrl: runbookUrl.trim() ? runbookUrl : null },
        })
        toast.success('Service created')
      }
      onDone()
    } catch {
      // The error is shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <DialogHeader>
        <DialogTitle>{service ? `Edit ${service.name}` : 'New service'}</DialogTitle>
        <DialogDescription>
          {service
            ? `Owned by ${service.teamName}.`
            : 'Reporters pick this service when they report an alert.'}
        </DialogDescription>
      </DialogHeader>
      {!service && (
        <div className="grid gap-2">
          <Label htmlFor="service-team">Team</Label>
          <select
            id="service-team"
            className={nativeSelectClass}
            value={teamId}
            onChange={(event) => setTeamId(event.target.value)}
            required
          >
            {teams.map((team) => (
              <option key={team.teamId} value={team.teamId}>
                {team.teamName}
              </option>
            ))}
          </select>
        </div>
      )}
      <div className="grid gap-2">
        <Label htmlFor="service-name">Name</Label>
        <Input
          id="service-name"
          value={name}
          onChange={(e) => setName(e.target.value)}
          maxLength={100}
          required
        />
      </div>
      <div className="grid gap-2">
        <Label htmlFor="service-description">Description</Label>
        <Textarea
          id="service-description"
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          maxLength={2000}
        />
      </div>
      <div className="grid gap-2">
        <Label htmlFor="service-runbook">Runbook link</Label>
        <Input
          id="service-runbook"
          type="url"
          placeholder="https://…"
          value={runbookUrl}
          onChange={(e) => setRunbookUrl(e.target.value)}
        />
      </div>
      <ErrorAlert error={mutation.error} />
      <DialogFooter>
        <Button type="submit" disabled={mutation.isPending || (!service && !teamId)}>
          {service ? 'Save changes' : 'Create service'}
        </Button>
      </DialogFooter>
    </form>
  )
}

export function ArchiveServiceDialog({ service, onClose }: { service: Service | null; onClose: () => void }) {
  const archive = useArchiveService()

  async function confirm() {
    if (!service) return
    try {
      await archive.mutateAsync(service.id)
      toast.success(`${service.name} archived`)
      onClose()
    } catch {
      // The error is shown in the dialog.
    }
  }

  return (
    <Dialog
      open={service !== null}
      onOpenChange={(open) => {
        if (!open) {
          archive.reset()
          onClose()
        }
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Archive {service?.name}?</DialogTitle>
          <DialogDescription>
            Archived services can no longer be picked for new alerts. Existing alerts and incidents are kept.
          </DialogDescription>
        </DialogHeader>
        <ErrorAlert error={archive.error} />
        <DialogFooter>
          <Button variant="destructive" onClick={confirm} disabled={archive.isPending}>
            Archive
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

export function ReassignServiceDialog({
  service,
  teams,
  onClose,
}: {
  service: Service | null
  teams: TeamOption[]
  onClose: () => void
}) {
  return (
    <Dialog open={service !== null} onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        {service && (
          <ReassignForm
            service={service}
            teams={teams.filter((t) => t.teamId !== service.teamId)}
            onDone={onClose}
          />
        )}
      </DialogContent>
    </Dialog>
  )
}

function ReassignForm({
  service,
  teams,
  onDone,
}: {
  service: Service
  teams: TeamOption[]
  onDone: () => void
}) {
  const [pickedTeamId, setTeamId] = useState('')
  const teamId = teams.some((t) => t.teamId === pickedTeamId) ? pickedTeamId : (teams[0]?.teamId ?? '')
  const reassign = useReassignService()

  async function submit(event: FormEvent) {
    event.preventDefault()
    try {
      const moved = await reassign.mutateAsync({ serviceId: service.id, teamId })
      toast.success(`${moved.name} now belongs to ${moved.teamName}`)
      onDone()
    } catch {
      // The error is shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <DialogHeader>
        <DialogTitle>Reassign {service.name}</DialogTitle>
        <DialogDescription>
          Currently owned by {service.teamName}. Existing alerts and incidents keep their team; future alerts
          route to the new team.
        </DialogDescription>
      </DialogHeader>
      <div className="grid gap-2">
        <Label htmlFor="reassign-team">New owning team</Label>
        <select
          id="reassign-team"
          className={nativeSelectClass}
          value={teamId}
          onChange={(event) => setTeamId(event.target.value)}
          required
        >
          {teams.map((team) => (
            <option key={team.teamId} value={team.teamId}>
              {team.teamName}
            </option>
          ))}
        </select>
        {teams.length === 0 && <p className="text-xs text-muted-foreground">No other team is known yet.</p>}
      </div>
      <ErrorAlert error={reassign.error} />
      <DialogFooter>
        <Button type="submit" disabled={!teamId || reassign.isPending}>
          Reassign
        </Button>
      </DialogFooter>
    </form>
  )
}
