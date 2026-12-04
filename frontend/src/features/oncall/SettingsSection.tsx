import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { useOnCallSettings, useUpdateSettings, type DayOfWeek, type OnCallSettings } from './api'
import { DAYS, dayLabel, ErrorAlert, nativeSelectClass, Section } from './Section'

const TIMEZONES: string[] =
  typeof Intl.supportedValuesOf === 'function' ? Intl.supportedValuesOf('timeZone') : []

export function SettingsSection({ teamId, canManage }: { teamId: string; canManage: boolean }) {
  const settings = useOnCallSettings(teamId)

  return (
    <Section
      title="Settings"
      description="When the rotation hands over and how long a responder has to acknowledge."
    >
      {settings.isError ? (
        <ErrorAlert error={settings.error} />
      ) : settings.isPending ? (
        <Skeleton className="h-24 w-full" />
      ) : canManage ? (
        <SettingsForm key={JSON.stringify(settings.data)} teamId={teamId} settings={settings.data} />
      ) : (
        <p className="text-sm">
          Handoff every {dayLabel(settings.data.handoffDay)} at {settings.data.handoffTime} (
          {settings.data.timezone}). Alerts escalate after {settings.data.ackTimeoutMinutes} minutes without
          acknowledgement.
          {!settings.data.configured && (
            <span className="text-muted-foreground"> These are the defaults.</span>
          )}
        </p>
      )}
    </Section>
  )
}

function SettingsForm({ teamId, settings }: { teamId: string; settings: OnCallSettings }) {
  const [timezone, setTimezone] = useState(settings.timezone)
  const [handoffDay, setHandoffDay] = useState<DayOfWeek>(settings.handoffDay)
  const [handoffTime, setHandoffTime] = useState(settings.handoffTime)
  const [ackTimeout, setAckTimeout] = useState(String(settings.ackTimeoutMinutes))
  const update = useUpdateSettings(teamId)

  async function submit(event: FormEvent) {
    event.preventDefault()
    try {
      await update.mutateAsync({
        timezone: timezone.trim(),
        handoffDay,
        handoffTime,
        ackTimeoutMinutes: Number(ackTimeout),
      })
      toast.success('On-call settings saved')
    } catch {
      // The error is shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      {!settings.configured && (
        <p className="text-sm text-muted-foreground">This team still uses the default settings.</p>
      )}
      <div className="grid gap-2">
        <Label htmlFor="oncall-timezone">Timezone</Label>
        <Input
          id="oncall-timezone"
          list="oncall-timezones"
          value={timezone}
          onChange={(event) => setTimezone(event.target.value)}
          required
        />
        <datalist id="oncall-timezones">
          {TIMEZONES.map((zone) => (
            <option key={zone} value={zone} />
          ))}
        </datalist>
      </div>
      <div className="grid grid-cols-2 gap-4">
        <div className="grid gap-2">
          <Label htmlFor="oncall-handoff-day">Handoff day</Label>
          <select
            id="oncall-handoff-day"
            className={nativeSelectClass}
            value={handoffDay}
            onChange={(event) => setHandoffDay(event.target.value as DayOfWeek)}
          >
            {DAYS.map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </div>
        <div className="grid gap-2">
          <Label htmlFor="oncall-handoff-time">Handoff time</Label>
          <Input
            id="oncall-handoff-time"
            type="time"
            value={handoffTime}
            onChange={(event) => setHandoffTime(event.target.value)}
            required
          />
        </div>
      </div>
      <div className="grid gap-2">
        <Label htmlFor="oncall-ack-timeout">Acknowledgement timeout (minutes)</Label>
        <Input
          id="oncall-ack-timeout"
          type="number"
          min={1}
          max={60}
          value={ackTimeout}
          onChange={(event) => setAckTimeout(event.target.value)}
          required
        />
      </div>
      <ErrorAlert error={update.error} />
      <div>
        <Button type="submit" disabled={update.isPending}>
          Save settings
        </Button>
      </div>
    </form>
  )
}
