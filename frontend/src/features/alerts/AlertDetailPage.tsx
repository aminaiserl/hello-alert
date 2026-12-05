import { ArrowLeft } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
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
import {
  incidentErrorMessage,
  useCreateIncident,
  useIncidentOfAlert,
  useLinkAlert,
  useTeamIncidents,
} from '@/features/incidents/api'
import {
  ALERT_STATUS_LABELS,
  alertErrorMessage,
  SEVERITIES,
  useAlert,
  useAlertAction,
  useChangeAlertSeverity,
  type Alert,
  type AlertAction,
  type AlertEvent,
} from './api'
import { SeverityBadge, StatusBadge } from './SeverityBadge'
import { formatTime, nativeSelectClass, useCanHandle } from './teams'

const ACTIONS: Partial<Record<Alert['status'], { action: AlertAction; label: string }>> = {
  CREATED: { action: 'acknowledge', label: 'Acknowledge' },
  ACKNOWLEDGED: { action: 'resolve', label: 'Resolve' },
  RESOLVED: { action: 'close', label: 'Close' },
}

export function AlertDetailPage() {
  const { alertId = '' } = useParams()
  const detail = useAlert(alertId)
  const canHandle = useCanHandle()

  if (detail.isError) {
    return (
      <div>
        <BackLink />
        <Callout variant="destructive">
          <AlertTitle>Could not load the alert</AlertTitle>
          <AlertDescription>{alertErrorMessage(detail.error)}</AlertDescription>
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

  const { alert, reporter, history, nextEscalationAt } = detail.data
  const handles = canHandle(alert.teamId)

  return (
    <div>
      <BackLink />
      <PageHeader
        title={alert.title}
        description={
          <span className="flex flex-wrap items-center gap-2">
            <SeverityBadge severity={alert.severity} />
            <StatusBadge label={ALERT_STATUS_LABELS[alert.status]} />
            {alert.routingState === 'NEEDS_ATTENTION' && (
              <StatusBadge label="Needs attention" tone="warning" />
            )}
            {alert.routingState === 'ESCALATED' && <StatusBadge label="Escalated to owner" tone="warning" />}
          </span>
        }
        actions={handles && <AlertActions alert={alert} />}
      />

      <div className="grid gap-6 lg:grid-cols-[1fr_22rem]">
        <div className="space-y-6">
          <Card>
            <CardContent className="space-y-4 pt-6">
              {alert.description ? (
                <p className="text-sm whitespace-pre-wrap">{alert.description}</p>
              ) : (
                <p className="text-sm text-muted-foreground">No description.</p>
              )}
              <dl className="grid grid-cols-[8rem_1fr] gap-x-4 gap-y-1 text-sm">
                <dt className="text-muted-foreground">Service</dt>
                <dd>{alert.serviceName}</dd>
                <dt className="text-muted-foreground">Team</dt>
                <dd>{alert.teamName}</dd>
                <dt className="text-muted-foreground">Reporter</dt>
                <dd>{reporter.fullName ?? 'Deactivated user'}</dd>
                <dt className="text-muted-foreground">Reported</dt>
                <dd>{formatTime(alert.createdAt)}</dd>
              </dl>
              {nextEscalationAt && (
                <p className="text-sm text-sev-high">
                  Escalates at {formatTime(nextEscalationAt)} unless someone acknowledges.
                </p>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-base">Routing and history</CardTitle>
            </CardHeader>
            <CardContent>
              <ol aria-label="History" className="space-y-3">
                {history.map((event) => (
                  <li key={event.id} className="text-sm">
                    <p>{describe(event)}</p>
                    {event.note && <p className="text-muted-foreground">{event.note}</p>}
                    <p className="text-xs text-muted-foreground">{formatTime(event.occurredAt)}</p>
                  </li>
                ))}
              </ol>
            </CardContent>
          </Card>
        </div>
        <IncidentCard alert={alert} handles={handles} />
      </div>
    </div>
  )
}

function BackLink() {
  return (
    <Link
      to="/alerts"
      className="mb-4 inline-flex items-center gap-1 text-sm text-muted-foreground hover:underline"
    >
      <ArrowLeft className="size-4" /> Alerts
    </Link>
  )
}

function names(people: AlertEvent['recipients']) {
  return people.map((p) => p.fullName ?? 'Deactivated user').join(', ')
}

/** One line describing a history entry. */
function describe(event: AlertEvent): string {
  const actor = event.actor?.fullName ?? 'Someone'
  switch (event.type) {
    case 'CREATED':
      return `Reported by ${actor}`
    case 'NOTIFIED':
      switch (event.step) {
        case 'RESPONDER':
          return `Notified the on-call responder: ${names(event.recipients)}`
        case 'RETRY':
          return `Not acknowledged in time; reminded ${names(event.recipients)}`
        case 'OWNER':
          return `Still not acknowledged; escalated to the team owner: ${names(event.recipients)}`
        default:
          return `Nobody was on call; notified every member: ${names(event.recipients)}`
      }
    case 'ACKNOWLEDGED':
      return `Acknowledged by ${actor}`
    case 'RESOLVED':
      return `Resolved by ${actor}`
    case 'CLOSED':
      return `Closed by ${actor}`
    case 'SEVERITY_CHANGED':
      return `${actor} changed severity from SEV${event.fromSeverity} to SEV${event.toSeverity}`
  }
}

function AlertActions({ alert }: { alert: Alert }) {
  const act = useAlertAction()
  const next = ACTIONS[alert.status]
  return (
    <>
      {next && (
        <Button
          disabled={act.isPending}
          onClick={() =>
            act.mutate(
              { alertId: alert.id, action: next.action },
              { onError: (error) => toast.error(alertErrorMessage(error)) },
            )
          }
        >
          {next.label}
        </Button>
      )}
      {alert.status !== 'CLOSED' && <SeverityDialog alert={alert} />}
    </>
  )
}

function SeverityDialog({ alert }: { alert: Alert }) {
  const [open, setOpen] = useState(false)
  const [severity, setSeverity] = useState(String(alert.severity))
  const [reason, setReason] = useState('')
  const change = useChangeAlertSeverity()

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    change.mutate(
      { alertId: alert.id, severity: Number(severity), reason },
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
              The change and its reason are recorded in the alert's history.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="alert-new-severity">New severity</Label>
            <select
              id="alert-new-severity"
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
            <Label htmlFor="alert-severity-reason">Reason</Label>
            <Textarea
              id="alert-severity-reason"
              value={reason}
              maxLength={1000}
              onChange={(e) => setReason(e.target.value)}
              required
            />
          </div>
          {change.isError && (
            <p role="alert" className="text-sm text-destructive">
              {alertErrorMessage(change.error)}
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

/** The linked incident, or (for team members) controls to create one or link to an open one. */
function IncidentCard({ alert, handles }: { alert: Alert; handles: boolean }) {
  const linked = useIncidentOfAlert(alert.id)
  const canLink = handles && alert.status !== 'CLOSED' && linked.isSuccess && linked.data === null
  const teamIncidents = useTeamIncidents(alert.teamId, canLink)
  const createIncident = useCreateIncident()
  const linkAlert = useLinkAlert()
  const navigate = useNavigate()
  const [target, setTarget] = useState('')
  const open = (teamIncidents.data ?? []).filter((i) => i.status !== 'CLOSED')

  function create() {
    createIncident.mutate(
      { alertIds: [alert.id] },
      { onSuccess: (detail) => navigate(`/incidents/${detail.incident.id}`) },
    )
  }

  function link(event: FormEvent) {
    event.preventDefault()
    linkAlert.mutate(
      { incidentId: target, alertId: alert.id },
      { onSuccess: (incident) => toast.success(`Linked to ${incident.key}`) },
    )
  }

  const error = createIncident.error ?? linkAlert.error

  return (
    <Card className="self-start">
      <CardHeader>
        <CardTitle className="text-base">Incident</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3 text-sm">
        {linked.data ? (
          <Link to={`/incidents/${linked.data.id}`} className="font-medium hover:underline">
            {linked.data.key} {linked.data.title}
          </Link>
        ) : (
          <p className="text-muted-foreground">Not part of an incident.</p>
        )}
        {canLink && (
          <>
            <Button onClick={create} disabled={createIncident.isPending}>
              Create incident
            </Button>
            {open.length > 0 && (
              <form onSubmit={link} className="space-y-2">
                <Label htmlFor="alert-link-incident">Link to incident</Label>
                <div className="flex gap-2">
                  <select
                    id="alert-link-incident"
                    className={nativeSelectClass}
                    value={target}
                    onChange={(e) => setTarget(e.target.value)}
                  >
                    <option value="">Choose an incident</option>
                    {open.map((i) => (
                      <option key={i.id} value={i.id}>
                        {i.key} {i.title}
                      </option>
                    ))}
                  </select>
                  <Button type="submit" variant="outline" disabled={!target || linkAlert.isPending}>
                    Link
                  </Button>
                </div>
              </form>
            )}
          </>
        )}
        {error && (
          <p role="alert" className="text-destructive">
            {incidentErrorMessage(error)}
          </p>
        )}
      </CardContent>
    </Card>
  )
}
