import { Plus, Search } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useServices } from '@/features/servicecatalog'
import { knowledgeErrorMessage, useKnowledgeSearch, usePlaybooks, useTeamOptions } from './api'

export const nativeSelectClass =
  'h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm shadow-xs outline-none focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50 dark:bg-input/30'

/** The selected team (`?teamId=`, defaulting to the first team the user can open). */
export function useSelectedTeam() {
  const { teams, isPending } = useTeamOptions()
  const [params, setParams] = useSearchParams()
  const requested = params.get('teamId')
  const team = teams.find((t) => t.teamId === requested) ?? teams[0] ?? null
  const select = (teamId: string) => setParams({ teamId }, { replace: true })
  return { teams, team, select, isPending }
}

export function PlaybooksPage() {
  const { teams, team, select, isPending } = useSelectedTeam()
  const teamId = team?.teamId ?? ''
  const [serviceId, setServiceId] = useState('')
  const services = useServices({ teamId })
  const teamServices = teamId ? (services.data ?? []).filter((s) => s.teamId === teamId) : []
  const playbooks = usePlaybooks(teamId, serviceId)
  const serviceName = new Map(teamServices.map((s) => [s.id, s.name]))

  if (!isPending && team === null) {
    return (
      <div>
        <PageHeader title="Playbooks" />
        <p className="py-8 text-center text-sm text-muted-foreground">
          You are not a member of any team yet, so there are no playbooks to show.
        </p>
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        title="Playbooks"
        description="Markdown runbooks of your team. Commands in code blocks feed the incident copilot."
        actions={
          team?.canManage && (
            <Button asChild>
              <Link to={`/playbooks/new?teamId=${teamId}`}>
                <Plus /> New playbook
              </Link>
            </Button>
          )
        }
      />

      <div className="mb-4 flex flex-wrap items-end gap-4">
        <div className="grid w-56 gap-2">
          <Label htmlFor="playbooks-team">Team</Label>
          <select
            id="playbooks-team"
            className={nativeSelectClass}
            value={teamId}
            onChange={(event) => {
              setServiceId('')
              select(event.target.value)
            }}
          >
            {teams.map((t) => (
              <option key={t.teamId} value={t.teamId}>
                {t.teamName}
              </option>
            ))}
          </select>
        </div>
        <div className="grid w-56 gap-2">
          <Label htmlFor="playbooks-service">Service</Label>
          <select
            id="playbooks-service"
            className={nativeSelectClass}
            value={serviceId}
            onChange={(event) => setServiceId(event.target.value)}
          >
            <option value="">All services</option>
            {teamServices.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="grid gap-6 lg:grid-cols-[1fr_22rem]">
        <div>
          {playbooks.isError ? (
            <Alert variant="destructive">
              <AlertTitle>Could not load playbooks</AlertTitle>
              <AlertDescription>{knowledgeErrorMessage(playbooks.error)}</AlertDescription>
            </Alert>
          ) : playbooks.isPending ? (
            <div className="space-y-2">
              <Skeleton className="h-9 w-full" />
              <Skeleton className="h-9 w-full" />
            </div>
          ) : playbooks.data.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">No playbooks yet.</p>
          ) : (
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Title</TableHead>
                  <TableHead>Services</TableHead>
                  <TableHead>Updated</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {playbooks.data.map((playbook) => (
                  <TableRow key={playbook.id} aria-label={playbook.title}>
                    <TableCell className="font-medium">
                      <Link to={`/playbooks/${playbook.id}`} className="hover:underline">
                        {playbook.title}
                      </Link>
                    </TableCell>
                    <TableCell>
                      <div className="flex flex-wrap gap-1">
                        {playbook.serviceIds.map((id) => (
                          <Badge key={id} variant="secondary">
                            {serviceName.get(id) ?? 'Archived service'}
                          </Badge>
                        ))}
                      </div>
                    </TableCell>
                    <TableCell className="text-muted-foreground">
                      {new Date(playbook.updatedAt).toLocaleDateString()}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </div>
        {teamId && <KnowledgeSearch key={teamId} teamId={teamId} />}
      </div>
    </div>
  )
}

/** Searches playbook sections and approved postmortems of the team (hybrid retrieval). */
function KnowledgeSearch({ teamId }: { teamId: string }) {
  const [query, setQuery] = useState('')
  const search = useKnowledgeSearch(teamId)

  function submit(event: FormEvent) {
    event.preventDefault()
    search.mutate(query)
  }

  return (
    <Card className="self-start">
      <CardHeader>
        <CardTitle className="text-base">Search knowledge</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <form onSubmit={submit} className="flex gap-2">
          <Input
            aria-label="Search knowledge"
            type="search"
            placeholder="e.g. connection pool exhausted"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
          <Button
            type="submit"
            variant="secondary"
            size="icon"
            aria-label="Search"
            disabled={search.isPending}
          >
            <Search />
          </Button>
        </form>
        {search.isError && <p className="text-sm text-destructive">{knowledgeErrorMessage(search.error)}</p>}
        {search.isSuccess && search.data.length === 0 && (
          <p className="text-sm text-muted-foreground">Nothing relevant found.</p>
        )}
        {search.isSuccess && search.data.length > 0 && (
          <ul className="space-y-3">
            {search.data.map((hit) => (
              <li key={`${hit.sourceType}-${hit.sourceId}-${hit.sectionId}`} className="text-sm">
                {hit.sourceType === 'PLAYBOOK' ? (
                  <Link
                    to={`/playbooks/${hit.sourceId}#${hit.sectionId}`}
                    className="font-medium hover:underline"
                  >
                    {hit.sectionHeading}
                  </Link>
                ) : (
                  <span className="font-medium">{hit.sectionHeading}</span>
                )}
                <p className="text-xs text-muted-foreground">
                  {hit.sourceType === 'PLAYBOOK' ? 'Playbook' : 'Postmortem'} · {hit.sourceTitle}
                </p>
                <p className="line-clamp-2 text-xs text-muted-foreground">{hit.excerpt}</p>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  )
}
