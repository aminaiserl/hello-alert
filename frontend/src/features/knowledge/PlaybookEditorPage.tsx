import { useState, type ChangeEvent, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { PageHeader } from '@/components/layout/PageHeader'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { Textarea } from '@/components/ui/textarea'
import { useServices } from '@/features/servicecatalog'
import {
  knowledgeErrorMessage,
  useCreatePlaybook,
  usePlaybook,
  useUpdatePlaybook,
  type Playbook,
} from './api'
import { MarkdownView } from './MarkdownView'

const MAX_MARKDOWN_BYTES = 1_048_576

/** `/playbooks/new?teamId=…` creates a playbook; `/playbooks/:playbookId/edit` overwrites one. */
export function PlaybookEditorPage() {
  const { playbookId } = useParams()
  const [params] = useSearchParams()
  const existing = usePlaybook(playbookId ?? '')

  if (!playbookId) return <PlaybookForm teamId={params.get('teamId') ?? ''} />
  if (existing.isError) {
    return (
      <Alert variant="destructive">
        <AlertTitle>Could not load the playbook</AlertTitle>
        <AlertDescription>{knowledgeErrorMessage(existing.error)}</AlertDescription>
      </Alert>
    )
  }
  if (existing.isPending) return <Skeleton className="h-64 w-full" />
  return <PlaybookForm key={existing.data.id} teamId={existing.data.teamId} playbook={existing.data} />
}

function firstHeading(markdown: string): string | null {
  return /^ {0,3}#{1,6}[ \t]+(.+?)[ \t#]*$/m.exec(markdown)?.[1]?.trim() ?? null
}

function PlaybookForm({ teamId, playbook }: { teamId: string; playbook?: Playbook }) {
  const navigate = useNavigate()
  const create = useCreatePlaybook()
  const update = useUpdatePlaybook()
  const services = useServices({ teamId })
  const teamServices = (services.data ?? []).filter((s) => s.teamId === teamId)

  const [title, setTitle] = useState(playbook?.title ?? '')
  const [markdown, setMarkdown] = useState(playbook?.markdown ?? '')
  const [serviceIds, setServiceIds] = useState<string[]>(playbook?.serviceIds ?? [])
  const [localError, setLocalError] = useState<string | null>(null)
  const mutation = playbook ? update : create
  const error = localError ?? (mutation.isError ? knowledgeErrorMessage(mutation.error) : null)

  function toggleService(serviceId: string, checked: boolean) {
    setServiceIds((ids) => (checked ? [...ids, serviceId] : ids.filter((id) => id !== serviceId)))
  }

  async function upload(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file) return
    if (file.size > MAX_MARKDOWN_BYTES) {
      setLocalError('The file is larger than 1 MB.')
      return
    }
    const text = await file.text()
    setLocalError(null)
    setMarkdown(text)
    if (!title.trim()) setTitle(firstHeading(text) ?? file.name.replace(/\.(md|markdown)$/i, ''))
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    if (new TextEncoder().encode(markdown).length > MAX_MARKDOWN_BYTES) {
      setLocalError('A playbook has at most 1 MB of Markdown.')
      return
    }
    setLocalError(null)
    const ordered = teamServices.map((s) => s.id).filter((id) => serviceIds.includes(id))
    const body = {
      title,
      markdown,
      serviceIds: [...ordered, ...serviceIds.filter((id) => !ordered.includes(id))],
    }
    const onSuccess = (saved: Playbook) => {
      toast.success(playbook ? 'Playbook saved' : 'Playbook created')
      navigate(`/playbooks/${saved.id}`)
    }
    if (playbook) update.mutate({ playbookId: playbook.id, body }, { onSuccess })
    else create.mutate({ teamId, body }, { onSuccess })
  }

  return (
    <form onSubmit={submit} className="max-w-4xl space-y-5">
      <PageHeader
        title={playbook ? 'Edit playbook' : 'New playbook'}
        description="Write Markdown or upload a .md file. Headings split it into sections; code blocks become commands."
      />

      <div className="grid gap-2">
        <Label htmlFor="playbook-title">Title</Label>
        <Input
          id="playbook-title"
          value={title}
          maxLength={200}
          onChange={(event) => setTitle(event.target.value)}
        />
      </div>

      <fieldset className="grid gap-2">
        <legend className="mb-2 text-sm font-medium">Services</legend>
        {teamServices.length === 0 ? (
          <p className="text-sm text-muted-foreground">This team has no services to tag.</p>
        ) : (
          <div className="flex flex-wrap gap-4">
            {teamServices.map((service) => (
              <label key={service.id} className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  className="size-4"
                  checked={serviceIds.includes(service.id)}
                  onChange={(event) => toggleService(service.id, event.target.checked)}
                />
                {service.name}
              </label>
            ))}
          </div>
        )}
      </fieldset>

      <div className="grid gap-2">
        <Label htmlFor="playbook-upload">Upload a .md file</Label>
        <Input id="playbook-upload" type="file" accept=".md,.markdown,text/markdown" onChange={upload} />
      </div>

      <Tabs defaultValue="write">
        <TabsList>
          <TabsTrigger value="write">Write</TabsTrigger>
          <TabsTrigger value="preview">Preview</TabsTrigger>
        </TabsList>
        <TabsContent value="write" className="grid gap-2">
          <Label htmlFor="playbook-markdown">Markdown</Label>
          <Textarea
            id="playbook-markdown"
            className="min-h-96 font-mono text-sm"
            value={markdown}
            onChange={(event) => setMarkdown(event.target.value)}
          />
        </TabsContent>
        <TabsContent value="preview" className="min-h-96 rounded-md border p-4">
          {markdown.trim() ? (
            <MarkdownView markdown={markdown} />
          ) : (
            <p className="text-sm text-muted-foreground">Nothing to preview yet.</p>
          )}
        </TabsContent>
      </Tabs>

      {error && (
        <Alert variant="destructive" role="alert">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}

      <div className="flex gap-2">
        <Button type="submit" disabled={mutation.isPending}>
          {playbook ? 'Save changes' : 'Create playbook'}
        </Button>
        <Button variant="outline" asChild>
          <Link to={playbook ? `/playbooks/${playbook.id}` : `/playbooks?teamId=${teamId}`}>Cancel</Link>
        </Button>
      </div>
    </form>
  )
}
