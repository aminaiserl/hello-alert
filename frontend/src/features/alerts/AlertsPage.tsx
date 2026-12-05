import { useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert as Callout, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import {
  ALERT_STATUS_LABELS,
  alertErrorMessage,
  SEVERITIES,
  useAlertAction,
  useAlerts,
  type Alert,
  type AlertAction,
  type AlertFilters,
  type AlertStatus,
} from './api'
import { ReportAlertDialog } from './ReportAlertDialog'
import { SeverityBadge, StatusBadge } from './SeverityBadge'
import { formatTime, nativeSelectClass, useCanHandle, useTeamOptions } from './teams'

const NO_FILTERS: AlertFilters = { teamId: '', status: '', severity: '', mine: false }

export function AlertsPage() {
  const [filters, setFilters] = useState<AlertFilters>(NO_FILTERS)
  const alerts = useAlerts(filters)
  const teams = useTeamOptions()
  const set = (changes: Partial<AlertFilters>) => setFilters((current) => ({ ...current, ...changes }))

  return (
    <div>
      <PageHeader
        title="Alerts"
        description="Alerts of your teams and the alerts you reported."
        actions={<ReportAlertDialog />}
      />

      <div className="mb-4 flex flex-wrap items-end gap-4">
        <div className="grid w-48 gap-2">
          <Label htmlFor="alerts-team">Team</Label>
          <select
            id="alerts-team"
            className={nativeSelectClass}
            value={filters.teamId}
            onChange={(e) => set({ teamId: e.target.value })}
          >
            <option value="">All teams</option>
            {teams.map((t) => (
              <option key={t.teamId} value={t.teamId}>
                {t.teamName}
              </option>
            ))}
          </select>
        </div>
        <div className="grid w-44 gap-2">
          <Label htmlFor="alerts-status">Status</Label>
          <select
            id="alerts-status"
            className={nativeSelectClass}
            value={filters.status}
            onChange={(e) => set({ status: e.target.value as AlertStatus | '' })}
          >
            <option value="">Any status</option>
            {Object.entries(ALERT_STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </div>
        <div className="grid w-44 gap-2">
          <Label htmlFor="alerts-severity">Severity</Label>
          <select
            id="alerts-severity"
            className={nativeSelectClass}
            value={filters.severity}
            onChange={(e) => set({ severity: e.target.value })}
          >
            <option value="">Any severity</option>
            {SEVERITIES.map((s) => (
              <option key={s.value} value={String(s.value)}>
                SEV{s.value} {s.label}
              </option>
            ))}
          </select>
        </div>
        <label className="flex h-9 items-center gap-2 text-sm">
          <input type="checkbox" checked={filters.mine} onChange={(e) => set({ mine: e.target.checked })} />
          Reported by me
        </label>
      </div>

      {alerts.isError ? (
        <Callout variant="destructive">
          <AlertTitle>Could not load alerts</AlertTitle>
          <AlertDescription>{alertErrorMessage(alerts.error)}</AlertDescription>
        </Callout>
      ) : alerts.isPending ? (
        <div className="space-y-2">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
        </div>
      ) : alerts.data.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">No alerts match these filters.</p>
      ) : (
        <AlertTable alerts={alerts.data} />
      )}
    </div>
  )
}

const NEXT_ACTION: Partial<Record<AlertStatus, { action: AlertAction; label: string }>> = {
  CREATED: { action: 'acknowledge', label: 'Acknowledge' },
  ACKNOWLEDGED: { action: 'resolve', label: 'Resolve' },
}

function AlertTable({ alerts }: { alerts: Alert[] }) {
  const canHandle = useCanHandle()
  const act = useAlertAction()

  function run(alert: Alert, action: AlertAction, label: string) {
    act.mutate(
      { alertId: alert.id, action },
      {
        onSuccess: () => toast.success(`${label}d: ${alert.title}`),
        onError: (error) => toast.error(alertErrorMessage(error)),
      },
    )
  }

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Severity</TableHead>
          <TableHead>Title</TableHead>
          <TableHead>Service</TableHead>
          <TableHead>Team</TableHead>
          <TableHead>Status</TableHead>
          <TableHead>Reported</TableHead>
          <TableHead className="text-right">Actions</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {alerts.map((alert) => {
          const next = NEXT_ACTION[alert.status]
          return (
            <TableRow key={alert.id} aria-label={alert.title}>
              <TableCell>
                <SeverityBadge severity={alert.severity} />
              </TableCell>
              <TableCell className="font-medium">
                <Link to={`/alerts/${alert.id}`} className="hover:underline">
                  {alert.title}
                </Link>
              </TableCell>
              <TableCell>{alert.serviceName}</TableCell>
              <TableCell>{alert.teamName}</TableCell>
              <TableCell>
                <div className="flex flex-wrap gap-1">
                  <StatusBadge label={ALERT_STATUS_LABELS[alert.status]} />
                  {alert.routingState === 'NEEDS_ATTENTION' && alert.status === 'CREATED' ? (
                    <StatusBadge label="Needs attention" tone="warning" />
                  ) : alert.routingState === 'NEEDS_ATTENTION' ? (
                    <StatusBadge label="Needs attention" tone="muted" />
                  ) : null}
                </div>
              </TableCell>
              <TableCell className="text-muted-foreground">{formatTime(alert.createdAt)}</TableCell>
              <TableCell className="text-right">
                {next && canHandle(alert.teamId) && (
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={act.isPending}
                    onClick={() => run(alert, next.action, next.label)}
                  >
                    {next.label}
                  </Button>
                )}
              </TableCell>
            </TableRow>
          )
        })}
      </TableBody>
    </Table>
  )
}
