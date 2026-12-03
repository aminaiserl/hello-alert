import { Link, useParams } from 'react-router'
import { useMe } from '@/auth/AuthProvider'
import { PageHeader } from '@/components/layout/PageHeader'
import { Skeleton } from '@/components/ui/skeleton'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { useTeam } from './api'
import { ErrorState } from './FormError'
import { MembersTab } from './MembersTab'
import { TransferOwnershipDialog } from './TransferOwnershipDialog'

export function TeamDetailPage() {
  const { teamId = '' } = useParams()
  const me = useMe()
  const team = useTeam(teamId)

  if (team.isPending) return <Skeleton className="h-32 w-full" />
  if (team.isError) return <ErrorState title="Could not load the team" error={team.error} />

  const detail = team.data
  const canManageMembers = me.isAdmin || detail.myRole === 'OWNER'

  return (
    <div>
      <p className="mb-2 text-sm">
        <Link to="/teams" className="text-muted-foreground hover:underline">
          ← Teams
        </Link>
      </p>
      <PageHeader
        title={detail.name}
        description={detail.description ?? undefined}
        actions={me.isAdmin && <TransferOwnershipDialog teamId={detail.id} />}
      />
      <Tabs defaultValue="members">
        <TabsList>
          <TabsTrigger value="members">Members ({detail.members.length})</TabsTrigger>
        </TabsList>
        <TabsContent value="members" className="pt-4">
          <MembersTab team={detail} canManage={canManageMembers} />
        </TabsContent>
      </Tabs>
    </div>
  )
}
