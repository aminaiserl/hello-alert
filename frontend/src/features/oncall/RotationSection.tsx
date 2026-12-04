import { ArrowDown, ArrowUp, X } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { useRotation, useTeamMembers, useUpdateRotation, type OnCallRotation } from './api'
import { ErrorAlert, nativeSelectClass, Section } from './Section'

interface Entry {
  userId: string
  name: string
  active: boolean
}

function displayName(entry: { fullName: string | null }) {
  return entry.fullName ?? 'Deactivated user'
}

function todayIso() {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
}

export function RotationSection({ teamId, canManage }: { teamId: string; canManage: boolean }) {
  const rotation = useRotation(teamId)

  return (
    <Section
      title="Rotation"
      description="The responder changes at every handoff, in this order. People who left the team are skipped."
    >
      {rotation.isError ? (
        <ErrorAlert error={rotation.error} />
      ) : rotation.isPending ? (
        <Skeleton className="h-24 w-full" />
      ) : canManage ? (
        <RotationEditor key={JSON.stringify(rotation.data)} teamId={teamId} rotation={rotation.data} />
      ) : rotation.data.members.length === 0 ? (
        <p className="text-sm text-muted-foreground">No rotation yet.</p>
      ) : (
        <>
          <ol className="list-decimal space-y-1 pl-5 text-sm">
            {rotation.data.members.map((member) => (
              <li key={member.userId}>
                {displayName(member)}
                {!member.active && <span className="text-muted-foreground"> (left the team)</span>}
              </li>
            ))}
          </ol>
          {rotation.data.startDate && (
            <p className="mt-2 text-xs text-muted-foreground">Started {rotation.data.startDate}</p>
          )}
        </>
      )}
    </Section>
  )
}

function RotationEditor({ teamId, rotation }: { teamId: string; rotation: OnCallRotation }) {
  const members = useTeamMembers(teamId)
  const update = useUpdateRotation(teamId)
  const [entries, setEntries] = useState<Entry[]>(
    rotation.members.map((m) => ({ userId: m.userId, name: displayName(m), active: m.active })),
  )
  const [startDate, setStartDate] = useState(rotation.startDate ?? todayIso())
  const [candidate, setCandidate] = useState('')

  const available = (members.data ?? []).filter((m) => !entries.some((e) => e.userId === m.userId))
  const selected = available.some((m) => m.userId === candidate) ? candidate : (available[0]?.userId ?? '')

  function move(index: number, by: number) {
    setEntries((current) => {
      const next = [...current]
      const [entry] = next.splice(index, 1)
      next.splice(index + by, 0, entry)
      return next
    })
  }

  function add() {
    const member = available.find((m) => m.userId === selected)
    if (member)
      setEntries((current) => [...current, { userId: member.userId, name: member.fullName, active: true }])
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    try {
      await update.mutateAsync({ userIds: entries.map((e) => e.userId), startDate })
      toast.success('Rotation saved')
    } catch {
      // The error is shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      {entries.length === 0 ? (
        <p className="text-sm text-muted-foreground">Nobody is in the rotation yet.</p>
      ) : (
        <ol className="space-y-1">
          {entries.map((entry, index) => (
            <li key={entry.userId} className="flex items-center gap-2 rounded-md border px-3 py-1 text-sm">
              <span className="w-5 text-muted-foreground">{index + 1}.</span>
              <span className="flex-1">
                {entry.name}
                {!entry.active && <span className="text-muted-foreground"> (left the team)</span>}
              </span>
              <Button
                type="button"
                variant="ghost"
                size="icon"
                aria-label={`Move ${entry.name} up`}
                disabled={index === 0}
                onClick={() => move(index, -1)}
              >
                <ArrowUp />
              </Button>
              <Button
                type="button"
                variant="ghost"
                size="icon"
                aria-label={`Move ${entry.name} down`}
                disabled={index === entries.length - 1}
                onClick={() => move(index, 1)}
              >
                <ArrowDown />
              </Button>
              <Button
                type="button"
                variant="ghost"
                size="icon"
                aria-label={`Remove ${entry.name}`}
                onClick={() => setEntries((current) => current.filter((e) => e.userId !== entry.userId))}
              >
                <X />
              </Button>
            </li>
          ))}
        </ol>
      )}
      <div className="flex items-end gap-2">
        <div className="grid flex-1 gap-2">
          <Label htmlFor="oncall-rotation-add">Add to rotation</Label>
          <select
            id="oncall-rotation-add"
            className={nativeSelectClass}
            value={selected}
            onChange={(event) => setCandidate(event.target.value)}
            disabled={available.length === 0}
          >
            {available.map((member) => (
              <option key={member.userId} value={member.userId}>
                {member.fullName}
              </option>
            ))}
          </select>
        </div>
        <Button type="button" variant="outline" onClick={add} disabled={!selected}>
          Add
        </Button>
      </div>
      <div className="grid gap-2">
        <Label htmlFor="oncall-rotation-start">Start date</Label>
        <Input
          id="oncall-rotation-start"
          type="date"
          value={startDate}
          onChange={(event) => setStartDate(event.target.value)}
          required
        />
        <p className="text-xs text-muted-foreground">
          The first shift starts at the first handoff on or after this date. Changes apply from the current
          shift on.
        </p>
      </div>
      <ErrorAlert error={update.error} />
      <div>
        <Button type="submit" disabled={update.isPending}>
          Save rotation
        </Button>
      </div>
    </form>
  )
}
