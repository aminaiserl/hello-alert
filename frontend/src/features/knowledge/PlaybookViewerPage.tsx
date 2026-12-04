import { Archive, Pencil } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Skeleton } from '@/components/ui/skeleton'
import { useServices } from '@/features/servicecatalog'
import { knowledgeErrorMessage, useArchivePlaybook, usePlaybook, useTeamOptions, type Playbook } from './api'
import { PlaybookSections } from './MarkdownView'

export function PlaybookViewerPage() {
  const { playbookId = '' } = useParams()
  const playbook = usePlaybook(playbookId)
  const { hash } = useLocation()

  useEffect(() => {
    if (playbook.data && hash) document.getElementById(hash.slice(1))?.scrollIntoView?.({ block: 'start' })
  }, [playbook.data, hash])

  return (
    <div>
      <p className="mb-2 text-sm">
        <Link
          to={playbook.data ? `/playbooks?teamId=${playbook.data.teamId}` : '/playbooks'}
          className="text-muted-foreground hover:underline"
        >
          ← Playbooks
        </Link>
      </p>
      {playbook.isError ? (
        <Alert variant="destructive">
          <AlertTitle>Could not load the playbook</AlertTitle>
          <AlertDescription>{knowledgeErrorMessage(playbook.error)}</AlertDescription>
        </Alert>
      ) : playbook.isPending ? (
        <div className="space-y-2">
          <Skeleton className="h-8 w-1/3" />
          <Skeleton className="h-40 w-full" />
        </div>
      ) : (
        <PlaybookView playbook={playbook.data} />
      )}
    </div>
  )
}

function PlaybookView({ playbook }: { playbook: Playbook }) {
  const { teams } = useTeamOptions()
  const canManage = teams.some((t) => t.teamId === playbook.teamId && t.canManage)
  const services = useServices({ teamId: playbook.teamId })
  const serviceName = new Map((services.data ?? []).map((s) => [s.id, s.name]))
  const [archiving, setArchiving] = useState(false)

  return (
    <>
      <PageHeader
        title={playbook.title}
        description={
          playbook.serviceIds.length > 0 && (
            <span className="flex flex-wrap gap-1">
              {playbook.serviceIds.map((id) => (
                <Badge key={id} variant="secondary">
                  {serviceName.get(id) ?? 'Archived service'}
                </Badge>
              ))}
            </span>
          )
        }
        actions={
          canManage && (
            <>
              <Button variant="outline" asChild>
                <Link to={`/playbooks/${playbook.id}/edit`}>
                  <Pencil /> Edit
                </Link>
              </Button>
              <Button variant="outline" onClick={() => setArchiving(true)}>
                <Archive /> Archive
              </Button>
            </>
          )
        }
      />
      <article className="max-w-4xl">
        <PlaybookSections sections={playbook.sections} />
      </article>
      <ArchivePlaybookDialog playbook={archiving ? playbook : null} onClose={() => setArchiving(false)} />
    </>
  )
}

function ArchivePlaybookDialog({ playbook, onClose }: { playbook: Playbook | null; onClose: () => void }) {
  const archive = useArchivePlaybook()
  const navigate = useNavigate()

  function confirm() {
    if (!playbook) return
    archive.mutate(playbook.id, {
      onSuccess: () => {
        toast.success('Playbook archived')
        onClose()
        navigate(`/playbooks?teamId=${playbook.teamId}`)
      },
    })
  }

  return (
    <Dialog open={playbook !== null} onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Archive {playbook?.title}?</DialogTitle>
          <DialogDescription>
            The playbook is hidden and no longer used by search or the copilot.
          </DialogDescription>
        </DialogHeader>
        {archive.isError && (
          <p role="alert" className="text-sm text-destructive">
            {knowledgeErrorMessage(archive.error)}
          </p>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button variant="destructive" onClick={confirm} disabled={archive.isPending}>
            Archive
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
