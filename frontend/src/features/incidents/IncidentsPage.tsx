import { useState } from 'react'
import { Link } from 'react-router'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert as Callout, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { SeverityBadge, StatusBadge } from '@/features/alerts/SeverityBadge'
import { formatTime, nativeSelectClass, useTeamOptions } from '@/features/alerts/teams'
import {
  INCIDENT_STATUS_LABELS,
  incidentErrorMessage,
  useIncidents,
  type IncidentFilters,
  type IncidentStatus,
} from './api'

export function IncidentsPage() {
  const [filters, setFilters] = useState<IncidentFilters>({ teamId: '', status: '' })
  const incidents = useIncidents(filters)
  const teams = useTeamOptions()
  const teamName = new Map(teams.map((t) => [t.teamId, t.teamName]))

  return (
    <div>
      <PageHeader title="Incidents" description="Incidents of your teams. Open one from an alert's page." />

      <div className="mb-4 flex flex-wrap items-end gap-4">
        <div className="grid w-48 gap-2">
          <Label htmlFor="incidents-team">Team</Label>
          <select
            id="incidents-team"
            className={nativeSelectClass}
            value={filters.teamId}
            onChange={(e) => setFilters({ ...filters, teamId: e.target.value })}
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
          <Label htmlFor="incidents-status">Status</Label>
          <select
            id="incidents-status"
            className={nativeSelectClass}
            value={filters.status}
            onChange={(e) => setFilters({ ...filters, status: e.target.value as IncidentStatus | '' })}
          >
            <option value="">Any status</option>
            {Object.entries(INCIDENT_STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </div>
      </div>

      {incidents.isError ? (
        <Callout variant="destructive">
          <AlertTitle>Could not load incidents</AlertTitle>
          <AlertDescription>{incidentErrorMessage(incidents.error)}</AlertDescription>
        </Callout>
      ) : incidents.isPending ? (
        <div className="space-y-2">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
        </div>
      ) : incidents.data.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">No incidents match these filters.</p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Incident</TableHead>
              <TableHead>Title</TableHead>
              <TableHead>Severity</TableHead>
              <TableHead>Status</TableHead>
              <TableHead>Team</TableHead>
              <TableHead>Opened</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {incidents.data.map((incident) => (
              <TableRow key={incident.id} aria-label={incident.title}>
                <TableCell className="font-medium">
                  <Link to={`/incidents/${incident.id}`} className="hover:underline">
                    {incident.key}
                  </Link>
                </TableCell>
                <TableCell>{incident.title}</TableCell>
                <TableCell>
                  <SeverityBadge severity={incident.severity} />
                </TableCell>
                <TableCell>
                  <StatusBadge label={INCIDENT_STATUS_LABELS[incident.status]} />
                </TableCell>
                <TableCell>{teamName.get(incident.teamId) ?? '—'}</TableCell>
                <TableCell className="text-muted-foreground">{formatTime(incident.openedAt)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </div>
  )
}
