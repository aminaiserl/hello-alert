import { Trash2 } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import {
  useCreateOverride,
  useDeleteOverride,
  useOverrides,
  useTeamMembers,
  type OnCallOverride,
} from './api'
import { ErrorAlert, nativeSelectClass, Section } from './Section'
import { formatInZone, isoToWallTime, wallTimeToIso } from './zonedTime'

const HOUR = 3_600_000

export function OverridesSection({
  teamId,
  canManage,
  timezone,
}: {
  teamId: string
  canManage: boolean
  timezone: string
}) {
  const overrides = useOverrides(teamId)
  const remove = useDeleteOverride(teamId)

  async function confirmDelete(override: OnCallOverride) {
    try {
      await remove.mutateAsync(override.id)
      toast.success('Override deleted')
    } catch {
      // The error is shown below the list.
    }
  }

  const name = (override: OnCallOverride) => override.fullName ?? 'Deactivated user'

  return (
    <Section
      title="Overrides"
      description={`Swaps and cover for vacations. They win over the rotation; the newest wins where they overlap. Times in ${timezone}.`}
    >
      {overrides.isError ? (
        <ErrorAlert error={overrides.error} />
      ) : overrides.isPending ? (
        <Skeleton className="h-16 w-full" />
      ) : overrides.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">No current or upcoming overrides.</p>
      ) : (
        <ul className="space-y-1">
          {overrides.data.map((override) => {
            const range = `${formatInZone(override.startsAt, timezone)} – ${formatInZone(override.endsAt, timezone)}`
            return (
              <li key={override.id} className="flex items-center gap-2 rounded-md border px-3 py-1 text-sm">
                <span className="flex-1">
                  <span className="font-medium">{name(override)}</span>{' '}
                  <span className="text-muted-foreground">{range}</span>
                </span>
                {canManage && (
                  <Button
                    variant="ghost"
                    size="icon"
                    aria-label={`Delete override for ${name(override)} from ${formatInZone(override.startsAt, timezone)}`}
                    disabled={remove.isPending}
                    onClick={() => confirmDelete(override)}
                  >
                    <Trash2 />
                  </Button>
                )}
              </li>
            )
          })}
        </ul>
      )}
      <ErrorAlert error={remove.error} />
      {canManage && <OverrideForm key={timezone} teamId={teamId} timezone={timezone} />}
    </Section>
  )
}

function OverrideForm({ teamId, timezone }: { teamId: string; timezone: string }) {
  const members = useTeamMembers(teamId)
  const create = useCreateOverride(teamId)
  const [userId, setUserId] = useState('')
  const [startsAt, setStartsAt] = useState(() => {
    const nextHour = Math.ceil(Date.now() / HOUR) * HOUR
    return isoToWallTime(new Date(nextHour).toISOString(), timezone)
  })
  const [endsAt, setEndsAt] = useState(() => {
    const nextHour = Math.ceil(Date.now() / HOUR) * HOUR
    return isoToWallTime(new Date(nextHour + 24 * HOUR).toISOString(), timezone)
  })
  const selected = userId || members.data?.[0]?.userId || ''

  async function submit(event: FormEvent) {
    event.preventDefault()
    try {
      await create.mutateAsync({
        userId: selected,
        startsAt: wallTimeToIso(startsAt, timezone),
        endsAt: wallTimeToIso(endsAt, timezone),
      })
      toast.success('Override added')
    } catch {
      // The error is shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="mt-4 grid gap-3 border-t pt-4">
      <div className="grid gap-2">
        <Label htmlFor="oncall-override-user">Responder</Label>
        <select
          id="oncall-override-user"
          className={nativeSelectClass}
          value={selected}
          onChange={(event) => setUserId(event.target.value)}
        >
          {(members.data ?? []).map((member) => (
            <option key={member.userId} value={member.userId}>
              {member.fullName}
            </option>
          ))}
        </select>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <div className="grid gap-2">
          <Label htmlFor="oncall-override-start">Starts</Label>
          <Input
            id="oncall-override-start"
            type="datetime-local"
            value={startsAt}
            onChange={(event) => setStartsAt(event.target.value)}
            required
          />
        </div>
        <div className="grid gap-2">
          <Label htmlFor="oncall-override-end">Ends</Label>
          <Input
            id="oncall-override-end"
            type="datetime-local"
            value={endsAt}
            onChange={(event) => setEndsAt(event.target.value)}
            required
          />
        </div>
      </div>
      <ErrorAlert error={create.error} />
      <div>
        <Button type="submit" disabled={create.isPending || !selected}>
          Add override
        </Button>
      </div>
    </form>
  )
}
