import { Download, Pencil, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { ApiRequestError } from '@/api/client'
import { Alert as Callout, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { Textarea } from '@/components/ui/textarea'
import { formatTime, nativeSelectClass } from '@/features/alerts/teams'
import { MarkdownView } from '@/features/knowledge'
import {
  downloadMarkdown,
  isVersionConflict,
  postmortemErrorMessage,
  POSTMORTEM_STATUS_LABELS,
  useApprove,
  useEditSection,
  usePostmortem,
  useTeamMembers,
  type FollowUpItem,
  type Postmortem,
  type PostmortemSection,
} from './api'

interface Editing {
  key: PostmortemSection['key']
  version: number
  content: string
  items: FollowUpItem[]
}

/**
 * Live postmortem draft panel embedded in the incident detail page (owned by the `postmortem` module).
 * Contract: rendered by the incidents feature as <IncidentPostmortemPanel incidentId=... teamId=... />.
 */
export function IncidentPostmortemPanel({ incidentId, teamId }: { incidentId: string; teamId: string }) {
  const postmortem = usePostmortem(incidentId)
  const members = useTeamMembers(teamId, postmortem.isSuccess)
  const edit = useEditSection(incidentId)
  const approve = useApprove(incidentId)
  const [editing, setEditing] = useState<Editing | null>(null)
  const [conflict, setConflict] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)

  if (postmortem.isPending) {
    return (
      <div className="space-y-2">
        <Skeleton className="h-6 w-1/2" />
        <Skeleton className="h-20 w-full" />
      </div>
    )
  }
  if (postmortem.isError) {
    const forbidden =
      postmortem.error instanceof ApiRequestError && postmortem.error.code === 'NOT_A_TEAM_MEMBER'
    return (
      <div className="rounded-lg border border-dashed p-4 text-sm text-muted-foreground">
        {forbidden
          ? "Only members of the incident's team can see its postmortem."
          : 'Postmortem draft is not available yet.'}
      </div>
    )
  }

  const draft = postmortem.data
  const locked = draft.status === 'APPROVED'
  const names = new Map<string, string>((members.data ?? []).map((m) => [m.userId, m.fullName]))

  const onFailure = (error: unknown) => {
    if (isVersionConflict(error)) {
      setConflict(true)
      setActionError(null)
    } else {
      setActionError(postmortemErrorMessage(error))
    }
  }

  const save = () => {
    if (!editing) return
    setActionError(null)
    const body =
      editing.key === 'followUps'
        ? { key: editing.key, version: editing.version, items: editing.items.filter((i) => i.text.trim()) }
        : { key: editing.key, version: editing.version, content: editing.content }
    edit.mutate(body, {
      onSuccess: () => {
        setEditing(null)
        toast.success('Section saved')
      },
      onError: onFailure,
    })
  }

  const reload = async () => {
    setConflict(false)
    setEditing(null)
    setActionError(null)
    await postmortem.refetch()
  }

  const exportMarkdown = async () => {
    try {
      await downloadMarkdown(incidentId, `${draft.title.split(':')[0] || 'postmortem'}-postmortem.md`)
    } catch (error) {
      setActionError(postmortemErrorMessage(error))
    }
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          {POSTMORTEM_STATUS_LABELS[draft.status]} · version {draft.version}
          {draft.approvedAt ? ` · approved ${formatTime(draft.approvedAt)}` : ''}
        </p>
        <Button variant="outline" size="sm" onClick={() => void exportMarkdown()}>
          <Download /> Export Markdown
        </Button>
      </div>

      {conflict && (
        <Callout variant="destructive">
          <AlertTitle>Someone changed this postmortem in the meantime.</AlertTitle>
          <AlertDescription>
            <p>Reload to see the latest version, then make your change again.</p>
            <Button size="sm" variant="outline" className="mt-2" onClick={() => void reload()}>
              Reload
            </Button>
          </AlertDescription>
        </Callout>
      )}
      {actionError && (
        <Callout variant="destructive">
          <AlertDescription>{actionError}</AlertDescription>
        </Callout>
      )}
      {draft.aiUnavailable && !locked && (
        <p className="text-xs text-muted-foreground">
          The assistant is unavailable, so AI sections were not updated. The timeline is still kept up to
          date.
        </p>
      )}

      {draft.sections.map((section) => (
        <SectionView
          key={section.key}
          section={section}
          names={names}
          locked={locked}
          editing={editing?.key === section.key ? editing : null}
          saving={edit.isPending}
          members={members.data ?? []}
          onEdit={() =>
            setEditing({
              key: section.key,
              version: draft.version,
              content: section.content,
              items: section.items.map((i) => ({ ...i })),
            })
          }
          onChange={setEditing}
          onCancel={() => setEditing(null)}
          onSave={save}
        />
      ))}

      <ApprovalPanel
        draft={draft}
        approving={approve.isPending}
        onApprove={() => {
          setActionError(null)
          approve.mutate(draft.version, {
            onSuccess: (result) =>
              toast.success(result.status === 'APPROVED' ? 'Postmortem approved' : 'Approval recorded'),
            onError: onFailure,
          })
        }}
      />
    </div>
  )
}

function SectionView({
  section,
  names,
  locked,
  editing,
  saving,
  members,
  onEdit,
  onChange,
  onCancel,
  onSave,
}: {
  section: PostmortemSection
  names: Map<string, string>
  locked: boolean
  editing: Editing | null
  saving: boolean
  members: { userId: string; fullName: string }[]
  onEdit: () => void
  onChange: (editing: Editing) => void
  onCancel: () => void
  onSave: () => void
}) {
  const isFollowUps = section.key === 'followUps'
  const empty = isFollowUps ? section.items.length === 0 : !section.content.trim()

  return (
    <section aria-label={section.title} className="rounded-lg border p-3">
      <div className="mb-2 flex items-center gap-2">
        <h3 className="text-sm font-medium">{section.title}</h3>
        <Badge variant={section.source === 'HUMAN' ? 'secondary' : 'outline'}>
          {section.source === 'HUMAN' ? 'Human' : 'AI'}
        </Badge>
        {!locked && !editing && (
          <Button
            variant="ghost"
            size="sm"
            className="ml-auto"
            aria-label={`Edit ${section.title}`}
            onClick={onEdit}
          >
            <Pencil />
          </Button>
        )}
      </div>

      {editing ? (
        <div className="space-y-2">
          {isFollowUps ? (
            <FollowUpsEditor editing={editing} members={members} onChange={onChange} />
          ) : (
            <Textarea
              aria-label={`${section.title} text`}
              rows={5}
              value={editing.content}
              onChange={(e) => onChange({ ...editing, content: e.target.value })}
            />
          )}
          <div className="flex gap-2">
            <Button size="sm" onClick={onSave} disabled={saving}>
              Save
            </Button>
            <Button size="sm" variant="ghost" onClick={onCancel}>
              Cancel
            </Button>
          </div>
        </div>
      ) : empty ? (
        <p className="text-sm text-muted-foreground italic">Not written yet.</p>
      ) : isFollowUps ? (
        <ul className="list-disc space-y-1 pl-5 text-sm">
          {section.items.map((item, index) => (
            <li key={index}>
              {item.text}
              {item.ownerId && (
                <span className="text-muted-foreground">
                  {' '}
                  — {names.get(item.ownerId) ?? 'owner assigned'}
                </span>
              )}
            </li>
          ))}
        </ul>
      ) : (
        <MarkdownView markdown={section.content} />
      )}
    </section>
  )
}

function FollowUpsEditor({
  editing,
  members,
  onChange,
}: {
  editing: Editing
  members: { userId: string; fullName: string }[]
  onChange: (editing: Editing) => void
}) {
  const update = (index: number, item: FollowUpItem) =>
    onChange({ ...editing, items: editing.items.map((existing, i) => (i === index ? item : existing)) })

  return (
    <div className="space-y-2">
      {editing.items.map((item, index) => (
        <div key={index} className="flex items-center gap-2">
          <Input
            aria-label={`Follow-up ${index + 1}`}
            value={item.text}
            onChange={(e) => update(index, { ...item, text: e.target.value })}
          />
          <select
            aria-label={`Owner of follow-up ${index + 1}`}
            className={`${nativeSelectClass} w-44`}
            value={item.ownerId ?? ''}
            onChange={(e) => update(index, { ...item, ownerId: e.target.value || null })}
          >
            <option value="">No owner</option>
            {members.map((m) => (
              <option key={m.userId} value={m.userId}>
                {m.fullName}
              </option>
            ))}
          </select>
          <Button
            variant="ghost"
            size="sm"
            aria-label={`Remove follow-up ${index + 1}`}
            onClick={() => onChange({ ...editing, items: editing.items.filter((_, i) => i !== index) })}
          >
            <Trash2 />
          </Button>
        </div>
      ))}
      <Button
        variant="outline"
        size="sm"
        onClick={() => onChange({ ...editing, items: [...editing.items, { text: '', ownerId: null }] })}
      >
        <Plus /> Add item
      </Button>
    </div>
  )
}

const SOLE_APPROVER_NOTES = {
  COMMANDER_IS_OWNER: "The team owner's approval alone finalizes it because the owner commands the incident.",
  NO_OTHER_MEMBER: "The team owner's approval alone finalizes it because the team has no other member.",
} as const

function ApprovalPanel({
  draft,
  approving,
  onApprove,
}: {
  draft: Postmortem
  approving: boolean
  onApprove: () => void
}) {
  const { approval } = draft
  const responders = approval.eligibleResponders.map((p) => p.fullName ?? 'a former member').join(', ')
  const needed =
    approval.nextStep === 'RESPONDER'
      ? `an incident responder${responders ? ` (${responders})` : ' (a team member who works on the incident)'}`
      : approval.nextStep === 'OWNER'
        ? `the team owner${approval.owner?.fullName ? `, ${approval.owner.fullName}` : ''}`
        : null

  return (
    <section aria-label="Approval" className="space-y-2 rounded-lg border p-3 text-sm">
      <h3 className="font-medium">Approval</h3>
      {approval.approvals.length > 0 && (
        <ul className="space-y-1">
          {approval.approvals.map((a) => (
            <li key={`${a.userId}-${a.step}`}>
              {a.fullName ?? 'A former member'} approved as{' '}
              {a.step === 'RESPONDER' ? 'incident responder' : 'team owner'}{' '}
              <span className="text-muted-foreground">
                (version {a.version}, {formatTime(a.approvedAt)})
              </span>
            </li>
          ))}
        </ul>
      )}
      {approval.soleApproverReason && (
        <p className="text-muted-foreground">{SOLE_APPROVER_NOTES[approval.soleApproverReason]}</p>
      )}
      {needed ? (
        <p>Needed next: {needed}.</p>
      ) : (
        <p className="text-muted-foreground">Approved and locked. It is now part of the team's knowledge.</p>
      )}
      {needed && (
        <p className="text-xs text-muted-foreground">Any edit clears the approvals collected so far.</p>
      )}
      {approval.canApprove && (
        <Button size="sm" onClick={onApprove} disabled={approving}>
          Approve version {draft.version}
        </Button>
      )}
    </section>
  )
}
