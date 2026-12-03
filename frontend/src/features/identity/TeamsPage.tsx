import { Link } from 'react-router'
import { useMe } from '@/auth/AuthProvider'
import { PageHeader } from '@/components/layout/PageHeader'
import { Badge } from '@/components/ui/badge'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useTeams } from './api'
import { CreateTeamDialog } from './CreateTeamDialog'
import { ErrorState } from './FormError'
import { roleLabel } from './roles'

export function TeamsPage() {
  const me = useMe()
  const teams = useTeams()

  return (
    <div>
      <PageHeader
        title="Teams"
        description={me.isAdmin ? 'All teams of this instance' : 'Teams you belong to'}
        actions={me.isAdmin && <CreateTeamDialog />}
      />
      {teams.isPending && <Skeleton className="h-24 w-full" />}
      {teams.isError && <ErrorState title="Could not load teams" error={teams.error} />}
      {teams.data && teams.data.length === 0 && (
        <p className="text-sm text-muted-foreground">
          {me.isAdmin ? 'No teams yet. Create the first one.' : 'You are not a member of any team yet.'}
        </p>
      )}
      {teams.data && teams.data.length > 0 && (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Team</TableHead>
              <TableHead>Owner</TableHead>
              <TableHead>Members</TableHead>
              <TableHead>Your role</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {teams.data.map((team) => (
              <TableRow key={team.id}>
                <TableCell>
                  <Link to={`/teams/${team.id}`} className="font-medium hover:underline">
                    {team.name}
                  </Link>
                  {team.description && <p className="text-xs text-muted-foreground">{team.description}</p>}
                </TableCell>
                <TableCell>{team.owner?.fullName ?? '—'}</TableCell>
                <TableCell>{team.memberCount}</TableCell>
                <TableCell>
                  {team.myRole ? <Badge variant="secondary">{roleLabel(team.myRole)}</Badge> : '—'}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </div>
  )
}
