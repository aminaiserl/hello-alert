import { ArrowRightLeft, Archive, BookOpen, Pencil, Plus } from 'lucide-react'
import { useDeferredValue, useMemo, useState } from 'react'
import { useMe } from '@/auth/AuthProvider'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useServices, useTeams, type Service } from './api'
import {
  ArchiveServiceDialog,
  nativeSelectClass,
  ReassignServiceDialog,
  ServiceFormDialog,
  type TeamOption,
} from './ServiceDialogs'

function byName(a: TeamOption, b: TeamOption) {
  return a.teamName.localeCompare(b.teamName)
}

export function ServicesPage() {
  const me = useMe()
  const [teamId, setTeamId] = useState('')
  const [search, setSearch] = useState('')
  const query = useDeferredValue(search)
  const allServices = useServices()
  const services = useServices({ teamId, query })
  const allTeams = useTeams(me.isAdmin)

  const [creating, setCreating] = useState(false)
  const [editing, setEditing] = useState<Service | null>(null)
  const [archiving, setArchiving] = useState<Service | null>(null)
  const [reassigning, setReassigning] = useState<Service | null>(null)

  /** Every team we know of: the user's own teams, the teams owning a service and, for the administrator, every team. */
  const knownTeams = useMemo(() => {
    const teams = new Map<string, TeamOption>()
    me.teams.forEach((t) => teams.set(t.teamId, { teamId: t.teamId, teamName: t.teamName }))
    allServices.data?.forEach((s) => teams.set(s.teamId, { teamId: s.teamId, teamName: s.teamName }))
    allTeams.data?.forEach((t) => teams.set(t.id, { teamId: t.id, teamName: t.name }))
    return [...teams.values()].sort(byName)
  }, [me.teams, allServices.data, allTeams.data])

  const ownedTeamIds = new Set(me.teams.filter((t) => t.role === 'OWNER').map((t) => t.teamId))
  const canManage = (service: Service) => me.isAdmin || ownedTeamIds.has(service.teamId)
  const creatableTeams = me.isAdmin ? knownTeams : knownTeams.filter((t) => ownedTeamIds.has(t.teamId))

  return (
    <div>
      <PageHeader
        title="Services"
        description="Every service and the team that owns it. Alerts for a service go to its owning team."
        actions={
          creatableTeams.length > 0 && (
            <Button onClick={() => setCreating(true)}>
              <Plus /> New service
            </Button>
          )
        }
      />

      <div className="mb-4 flex flex-wrap items-end gap-4">
        <div className="grid w-56 gap-2">
          <Label htmlFor="services-team-filter">Team</Label>
          <select
            id="services-team-filter"
            className={nativeSelectClass}
            value={teamId}
            onChange={(event) => setTeamId(event.target.value)}
          >
            <option value="">All teams</option>
            {knownTeams.map((team) => (
              <option key={team.teamId} value={team.teamId}>
                {team.teamName}
              </option>
            ))}
          </select>
        </div>
        <div className="grid w-72 gap-2">
          <Label htmlFor="services-search">Search services</Label>
          <Input
            id="services-search"
            type="search"
            placeholder="Service or team name"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
        </div>
      </div>

      {services.isError ? (
        <Alert variant="destructive">
          <AlertTitle>Could not load services</AlertTitle>
          <AlertDescription>Please try again in a moment.</AlertDescription>
        </Alert>
      ) : services.isPending ? (
        <div className="space-y-2">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
        </div>
      ) : services.data.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">No services found.</p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Name</TableHead>
              <TableHead>Team</TableHead>
              <TableHead>Description</TableHead>
              <TableHead className="w-0">
                <span className="sr-only">Actions</span>
              </TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {services.data.map((service) => (
              <TableRow key={service.id} aria-label={service.name}>
                <TableCell className="font-medium">{service.name}</TableCell>
                <TableCell>{service.teamName}</TableCell>
                <TableCell className="max-w-md truncate text-muted-foreground">
                  {service.description}
                </TableCell>
                <TableCell>
                  <div className="flex justify-end gap-1">
                    {service.runbookUrl && (
                      <Button variant="ghost" size="icon" asChild>
                        <a
                          href={service.runbookUrl}
                          target="_blank"
                          rel="noreferrer noopener"
                          aria-label={`Runbook for ${service.name}`}
                          title="Open runbook"
                        >
                          <BookOpen />
                        </a>
                      </Button>
                    )}
                    {canManage(service) && (
                      <>
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={`Edit ${service.name}`}
                          title="Edit"
                          onClick={() => setEditing(service)}
                        >
                          <Pencil />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={`Archive ${service.name}`}
                          title="Archive"
                          onClick={() => setArchiving(service)}
                        >
                          <Archive />
                        </Button>
                      </>
                    )}
                    {me.isAdmin && (
                      <Button
                        variant="ghost"
                        size="icon"
                        aria-label={`Reassign ${service.name}`}
                        title="Reassign to another team"
                        onClick={() => setReassigning(service)}
                      >
                        <ArrowRightLeft />
                      </Button>
                    )}
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      <ServiceFormDialog open={creating} onOpenChange={setCreating} teams={creatableTeams} />
      <ServiceFormDialog
        open={editing !== null}
        onOpenChange={(open) => !open && setEditing(null)}
        service={editing ?? undefined}
        teams={[]}
      />
      <ArchiveServiceDialog service={archiving} onClose={() => setArchiving(null)} />
      <ReassignServiceDialog service={reassigning} teams={knownTeams} onClose={() => setReassigning(null)} />
    </div>
  )
}
