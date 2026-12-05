import { ArrowLeft, X } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router'
import { toast } from 'sonner'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert as Callout, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Textarea } from '@/components/ui/textarea'
import { ALERT_STATUS_LABELS, SEVERITIES } from '@/features/alerts/api'
import { SeverityBadge, StatusBadge } from '@/features/alerts/SeverityBadge'
import { formatTime, nativeSelectClass, useCanHandle } from '@/features/alerts/teams'
import { CopilotPanel } from '@/features/copilot'
import { IncidentPostmortemPanel } from '@/features/postmortem'
import {
  INCIDENT_STATUS_LABELS,
  incidentErrorMessage,
  NEXT_STATUSES,
  useAddNote,
  useAssignCommander,
  useChangeIncidentSeverity,
  useChangeIncidentStatus,
  useIncident,
  useTeamMembers,
  useTimeline,
  useUnlinkAlert,
  type Incident,
  type IncidentDetail,
} from './api'

export function IncidentDetailPage() {
  const { incidentId = '' } = useParams()
  const detail = useIncident(incidentId)
  const canHandle = useCanHandle()

  if (detail.isError) {
    return (
      <div>
        <BackLink />
        <Callout variant="destructive">
          <AlertTitle>Could not load the incident</AlertTitle>
          <AlertDescription>{incidentErrorMessage(detail.error)}</AlertDescription>
        </Callout>
      </div>
    )
  }
  if (detail.isPending) {
    return (
      <div className="space-y-3">
        <Skeleton className="h-8 w-1/2" />
        <Skeleton className="h-32 w-full" />
      </div>
    )
  }

  const { incident, commander, teamName } = detail.data
  const handles = canHandle(incident.teamId)

  return (
    <div>
      <BackLink />
      <PageHeader
        title={`${incident.key} ${incident.title}`}
        description={
          <span className="flex flex-wrap items-center gap-2">
            <SeverityBadge severity={incident.severity} />
            <StatusBadge label={INCIDENT_STATUS_LABELS[incident.status]} />
          </span>
        }
        actions={handles && <StatusControls incident={incident} commanderId={commander?.userId ?? ''} />}
      />

      <div className="grid gap-6 xl:grid-cols-[1fr_26rem]">
        <div className="space-y-6">
          <Card>
            <CardContent className="pt-6">
              <dl className="grid grid-cols-[8rem_1fr] gap-x-4 gap-y-1 text-sm">
                <dt className="text-muted-foreground">Team</dt>
                <dd>{teamName ?? '—'}</dd>
                <dt className="text-muted-foreground">Commander</dt>
                <dd>{commander?.fullName ?? '—'}</dd>
                <dt className="text-muted-foreground">Opened</dt>
                <dd>{formatTime(incident.openedAt)}</dd>
                {incident.resolvedAt && (
                  <>
                    <dt className="text-muted-foreground">Resolved</dt>
                    <dd>{formatTime(incident.resolvedAt)}</dd>
                  </>
                )}
                {incident.closedAt && (
                  <>
                    <dt className="text-muted-foreground">Closed</dt>
                    <dd>{formatTime(incident.closedAt)}</dd>
                  </>
                )}
              </dl>
            </CardContent>
          </Card>
          <LinkedAlerts detail={detail.data} handles={handles} />
          <Timeline incident={incident} handles={handles} />
        </div>
        <div className="space-y-6">
          <section aria-label="Copilot" className="space-y-2">
            <h2 className="text-sm font-medium">Runbook copilot</h2>
            <CopilotPanel incidentId={incident.id} teamId={incident.teamId} />
          </section>
          <section aria-label="Postmortem" className="space-y-2">
            <h2 className="text-sm font-medium">Postmortem</h2>
            <IncidentPostmortemPanel incidentId={incident.id} teamId={incident.teamId} />
          </section>
        </div>
      </div>
    </div>
  )
}

function BackLink() {
  return (
    <Link
      to="/incidents"
      className="mb-4 inline-flex items-center gap-1 text-sm text-muted-foreground hover:underline"
    >
      <ArrowLeft className="size-4" /> Incidents
    </Link>
  )
}

function StatusControls({ incident, commanderId }: { incident: Incident; commanderId: string }) {
  const change = useChangeIncidentStatus()
  return (
    <>
      {NEXT_STATUSES[incident.status].map((next) => (
        <Button
          key={next.status}
          variant={next.status === 'INVESTIGATING' && incident.status === 'RESOLVED' ? 'outline' : 'default'}
          disabled={change.isPending}
          onClick={() =>
            change.mutate(
              { incidentId: incident.id, status: next.status },
              { onError: (error) => toast.error(incidentErrorMessage(error)) },
            )
          }
        >
          {next.label}
        </Button>
      ))}
      {incident.status !== 'CLOSED' && (
        <>
          <SeverityDialog incident={incident} />
          <CommanderDialog incident={incident} currentId={commanderId} />
        </>
      )}
    </>
  )
}

function SeverityDialog({ incident }: { incident: Incident }) {
  const [open, setOpen] = useState(false)
  const [severity, setSeverity] = useState(String(incident.severity))
  const [reason, setReason] = useState('')
  const change = useChangeIncidentSeverity()

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    change.mutate(
      { incidentId: incident.id, severity: Number(severity), reason },
      {
        onSuccess: () => {
          toast.success('Severity changed')
          setOpen(false)
          setReason('')
        },
      },
    )
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (!next) change.reset()
      }}
    >
      <DialogTrigger asChild>
        <Button variant="outline">Change severity</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>Change severity</DialogTitle>
            <DialogDescription>
              From now on, linking alerts no longer changes the incident's severity.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="incident-new-severity">New severity</Label>
            <select
              id="incident-new-severity"
              className={nativeSelectClass}
              value={severity}
              onChange={(e) => setSeverity(e.target.value)}
            >
              {SEVERITIES.map((s) => (
                <option key={s.value} value={String(s.value)}>
                  SEV{s.value} {s.label}
                </option>
              ))}
            </select>
          </div>
          <div className="space-y-2">
            <Label htmlFor="incident-severity-reason">Reason</Label>
            <Textarea
              id="incident-severity-reason"
              value={reason}
              maxLength={1000}
              onChange={(e) => setReason(e.target.value)}
              required
            />
          </div>
          {change.isError && (
            <p role="alert" className="text-sm text-destructive">
              {incidentErrorMessage(change.error)}
            </p>
          )}
          <DialogFooter>
            <Button type="submit" disabled={change.isPending || !reason.trim()}>
              Save
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}

function CommanderDialog({ incident, currentId }: { incident: Incident; currentId: string }) {
  const [open, setOpen] = useState(false)
  const [userId, setUserId] = useState(currentId)
  const members = useTeamMembers(incident.teamId, open)
  const assign = useAssignCommander()

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    assign.mutate(
      { incidentId: incident.id, userId },
      {
        onSuccess: () => {
          toast.success('Commander changed')
          setOpen(false)
        },
      },
    )
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (next) setUserId(currentId)
        else assign.reset()
      }}
    >
      <DialogTrigger asChild>
        <Button variant="outline">Change commander</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>Change commander</DialogTitle>
            <DialogDescription>
              The commander leads the response. Pick a member of the team.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="incident-new-commander">New commander</Label>
            <select
              id="incident-new-commander"
              className={nativeSelectClass}
              value={userId}
              disabled={!members.data}
              onChange={(e) => setUserId(e.target.value)}
            >
              {!members.data?.some((m) => m.userId === userId) && <option value={userId}>—</option>}
              {[...(members.data ?? [])]
                .sort((a, b) => a.fullName.localeCompare(b.fullName))
                .map((member) => (
                  <option key={member.userId} value={member.userId}>
                    {member.fullName}
                  </option>
                ))}
            </select>
          </div>
          {(members.isError || assign.isError) && (
            <p role="alert" className="text-sm text-destructive">
              {incidentErrorMessage(members.isError ? members.error : assign.error)}
            </p>
          )}
          <DialogFooter>
            <Button type="submit" disabled={assign.isPending || !userId || userId === currentId}>
              Save
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}

function LinkedAlerts({ detail, handles }: { detail: IncidentDetail; handles: boolean }) {
  const unlink = useUnlinkAlert()
  const { incident, alerts } = detail
  const canUnlink = handles && incident.status !== 'CLOSED' && alerts.length > 1

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">Linked alerts</CardTitle>
      </CardHeader>
      <CardContent>
        <ul className="divide-y">
          {alerts.map((alert) => (
            <li key={alert.id} className="flex items-center gap-3 py-2 text-sm">
              <SeverityBadge severity={alert.severity} />
              <div className="min-w-0 flex-1">
                <Link to={`/alerts/${alert.id}`} className="font-medium hover:underline">
                  {alert.title}
                </Link>
                <p className="text-xs text-muted-foreground">{alert.serviceName}</p>
              </div>
              <StatusBadge label={ALERT_STATUS_LABELS[alert.status]} tone="muted" />
              {canUnlink && (
                <Button
                  variant="ghost"
                  size="icon"
                  aria-label={`Unlink ${alert.title}`}
                  disabled={unlink.isPending}
                  onClick={() =>
                    unlink.mutate(
                      { incidentId: incident.id, alertId: alert.id },
                      { onError: (error) => toast.error(incidentErrorMessage(error)) },
                    )
                  }
                >
                  <X className="size-4" />
                </Button>
              )}
            </li>
          ))}
        </ul>
        <p className="mt-2 text-xs text-muted-foreground">
          Link more alerts from their alert page.
          {incident.severityOverridden
            ? ' The severity was set by hand.'
            : ' The severity follows the most severe alert.'}
        </p>
      </CardContent>
    </Card>
  )
}

function Timeline({ incident, handles }: { incident: Incident; handles: boolean }) {
  const entries = useTimeline(incident.id)
  const addNote = useAddNote()
  const [text, setText] = useState('')

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    addNote.mutate({ incidentId: incident.id, text }, { onSuccess: () => setText('') })
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">Timeline</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {handles && (
          <form onSubmit={onSubmit} className="space-y-2">
            <Label htmlFor="incident-note">Add a note</Label>
            <Textarea
              id="incident-note"
              value={text}
              maxLength={10000}
              placeholder="What did you find or do?"
              onChange={(e) => setText(e.target.value)}
            />
            {addNote.isError && (
              <p role="alert" className="text-sm text-destructive">
                {incidentErrorMessage(addNote.error)}
              </p>
            )}
            <Button type="submit" size="sm" disabled={addNote.isPending || !text.trim()}>
              Add note
            </Button>
          </form>
        )}
        {entries.isError ? (
          <p className="text-sm text-destructive">{incidentErrorMessage(entries.error)}</p>
        ) : entries.isPending ? (
          <Skeleton className="h-16 w-full" />
        ) : (
          <ol aria-label="Timeline" className="space-y-3 border-l pl-4">
            {entries.data.map((entry) => {
              const text =
                entry.type === 'NOTE' && typeof entry.details.text === 'string' ? entry.details.text : null
              return (
                <li key={entry.id} className="text-sm">
                  {text && text !== entry.summary ? (
                    <>
                      <p className="font-medium">{entry.summary}</p>
                      <p className="whitespace-pre-wrap">{text}</p>
                    </>
                  ) : (
                    <p className={entry.type === 'NOTE' ? 'whitespace-pre-wrap' : undefined}>
                      {entry.summary}
                    </p>
                  )}
                  <p className="text-xs text-muted-foreground">
                    {formatTime(entry.occurredAt)} · {entry.actor?.fullName ?? 'System'}
                  </p>
                </li>
              )
            })}
          </ol>
        )}
      </CardContent>
    </Card>
  )
}
