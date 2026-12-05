import { useState } from 'react'
import { Link } from 'react-router'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert as Callout, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { StatusBadge } from '@/features/alerts/SeverityBadge'
import { formatTime, nativeSelectClass, useTeamOptions } from '@/features/alerts/teams'
import {
  POSTMORTEM_STATUS_LABELS,
  postmortemErrorMessage,
  usePostmortems,
  type PostmortemStatus,
} from './api'

export function PostmortemsPage() {
  const [status, setStatus] = useState<PostmortemStatus | ''>('')
  const postmortems = usePostmortems(status)
  const teams = useTeamOptions()
  const teamName = new Map(teams.map((t) => [t.teamId, t.teamName]))

  return (
    <div>
      <PageHeader
        title="Postmortems"
        description="Postmortems of your teams' incidents. Open one on its incident's page to edit and approve it."
      />

      <div className="mb-4 flex flex-wrap items-end gap-4">
        <div className="grid w-44 gap-2">
          <Label htmlFor="postmortems-status">Status</Label>
          <select
            id="postmortems-status"
            className={nativeSelectClass}
            value={status}
            onChange={(e) => setStatus(e.target.value as PostmortemStatus | '')}
          >
            <option value="">Any status</option>
            {Object.entries(POSTMORTEM_STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </div>
      </div>

      {postmortems.isError ? (
        <Callout variant="destructive">
          <AlertTitle>Could not load postmortems</AlertTitle>
          <AlertDescription>{postmortemErrorMessage(postmortems.error)}</AlertDescription>
        </Callout>
      ) : postmortems.isPending ? (
        <div className="space-y-2">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
        </div>
      ) : postmortems.data.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">No postmortems match this filter.</p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Postmortem</TableHead>
              <TableHead>Status</TableHead>
              <TableHead>Team</TableHead>
              <TableHead>Version</TableHead>
              <TableHead>Updated</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {postmortems.data.map((postmortem) => (
              <TableRow key={postmortem.id} aria-label={postmortem.title}>
                <TableCell className="font-medium">
                  <Link to={`/incidents/${postmortem.incidentId}`} className="hover:underline">
                    {postmortem.title}
                  </Link>
                </TableCell>
                <TableCell>
                  <StatusBadge label={POSTMORTEM_STATUS_LABELS[postmortem.status]} />
                </TableCell>
                <TableCell>{teamName.get(postmortem.teamId) ?? '—'}</TableCell>
                <TableCell>{postmortem.version}</TableCell>
                <TableCell className="text-muted-foreground">{formatTime(postmortem.updatedAt)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </div>
  )
}
