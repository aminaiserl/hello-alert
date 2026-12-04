import { useMemo } from 'react'
import { useSearchParams } from 'react-router'
import { useMe } from '@/auth/AuthProvider'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useAllTeams, useCurrentOnCall, useOnCallSettings, useUpcomingShifts, type OnCallShift } from './api'
import { OverridesSection } from './OverridesSection'
import { RotationSection } from './RotationSection'
import { nativeSelectClass, Section } from './Section'
import { SettingsSection } from './SettingsSection'
import { formatInZone } from './zonedTime'

interface TeamOption {
  teamId: string
  teamName: string
}

export function OncallPage() {
  const me = useMe()
  const allTeams = useAllTeams({ enabled: me.isAdmin })
  const [params, setParams] = useSearchParams()

  const teams = useMemo(() => {
    const byId = new Map<string, TeamOption>()
    me.teams.forEach((t) => byId.set(t.teamId, { teamId: t.teamId, teamName: t.teamName }))
    allTeams.data?.forEach((t) => byId.set(t.id, { teamId: t.id, teamName: t.name }))
    return [...byId.values()].sort((a, b) => a.teamName.localeCompare(b.teamName))
  }, [me.teams, allTeams.data])

  const requested = params.get('team')
  const teamId = teams.some((t) => t.teamId === requested) ? requested! : (teams[0]?.teamId ?? '')
  const canManage = me.isAdmin || me.teams.some((t) => t.teamId === teamId && t.role === 'OWNER')

  return (
    <div>
      <PageHeader
        title="On-call"
        description="Who is on call now, the coming weeks, and the team's rotation and overrides."
        actions={
          teams.length > 0 && (
            <div className="flex items-center gap-2">
              <Label htmlFor="oncall-team">Team</Label>
              <select
                id="oncall-team"
                className={`${nativeSelectClass} w-56`}
                value={teamId}
                onChange={(event) => setParams({ team: event.target.value })}
              >
                {teams.map((team) => (
                  <option key={team.teamId} value={team.teamId}>
                    {team.teamName}
                  </option>
                ))}
              </select>
            </div>
          )
        }
      />
      {teamId ? (
        <TeamOnCall key={teamId} teamId={teamId} canManage={canManage} />
      ) : me.isAdmin && allTeams.isPending ? (
        <Skeleton className="h-24 w-full" />
      ) : (
        <p className="py-8 text-center text-sm text-muted-foreground">
          You are not a member of any team yet, so there is no on-call schedule to show.
        </p>
      )}
    </div>
  )
}

function TeamOnCall({ teamId, canManage }: { teamId: string; canManage: boolean }) {
  const current = useCurrentOnCall(teamId)
  const shifts = useUpcomingShifts(teamId)
  const settings = useOnCallSettings(teamId)
  const timezone = shifts.data?.timezone ?? settings.data?.timezone ?? 'UTC'

  return (
    <div className="grid gap-4">
      {current.isError || shifts.isError ? (
        <Alert variant="destructive">
          <AlertTitle>Could not load the on-call schedule</AlertTitle>
          <AlertDescription>Please try again in a moment.</AlertDescription>
        </Alert>
      ) : (
        <>
          <Section title="On call now">
            {current.isPending ? (
              <Skeleton className="h-10 w-full" />
            ) : current.data.shift ? (
              <CurrentShift shift={current.data.shift} timezone={timezone} />
            ) : (
              <div>
                <p className="font-medium">Nobody is on call</p>
                <p className="text-sm text-muted-foreground">
                  New alerts notify every team member until the rotation or an override covers this time.
                </p>
              </div>
            )}
          </Section>
          <Section title="Next 8 weeks" description={`Times in ${timezone}.`}>
            {shifts.isPending ? (
              <Skeleton className="h-24 w-full" />
            ) : shifts.data.shifts.length === 0 ? (
              <p className="text-sm text-muted-foreground">No shifts scheduled in the next 8 weeks.</p>
            ) : (
              <ShiftTable shifts={shifts.data.shifts} timezone={timezone} />
            )}
          </Section>
        </>
      )}
      <div className="grid gap-4 lg:grid-cols-2">
        <RotationSection teamId={teamId} canManage={canManage} />
        <OverridesSection teamId={teamId} canManage={canManage} timezone={timezone} />
      </div>
      <SettingsSection teamId={teamId} canManage={canManage} />
    </div>
  )
}

function SourceBadge({ shift }: { shift: OnCallShift }) {
  return shift.source === 'OVERRIDE' ? <Badge>Override</Badge> : <Badge variant="secondary">Rotation</Badge>
}

function CurrentShift({ shift, timezone }: { shift: OnCallShift; timezone: string }) {
  return (
    <div className="flex flex-wrap items-center gap-3">
      <span className="text-lg font-semibold">{shift.fullName}</span>
      {shift.source === 'OVERRIDE' && <Badge>Override</Badge>}
      <span className="text-sm text-muted-foreground">until {formatInZone(shift.endsAt, timezone)}</span>
    </div>
  )
}

function ShiftTable({ shifts, timezone }: { shifts: OnCallShift[]; timezone: string }) {
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Responder</TableHead>
          <TableHead>From</TableHead>
          <TableHead>Until</TableHead>
          <TableHead>Source</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {shifts.map((shift) => (
          <TableRow key={`${shift.startsAt}-${shift.userId}`}>
            <TableCell className="font-medium">{shift.fullName}</TableCell>
            <TableCell>{formatInZone(shift.startsAt, timezone)}</TableCell>
            <TableCell>{formatInZone(shift.endsAt, timezone)}</TableCell>
            <TableCell>
              <SourceBadge shift={shift} />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  )
}
