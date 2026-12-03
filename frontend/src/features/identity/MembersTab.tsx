import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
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
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useAddMember, useRemoveMember, type TeamDetail, type TeamMember } from './api'
import { FormError } from './FormError'
import { roleLabel } from './roles'

export function MembersTab({ team, canManage }: { team: TeamDetail; canManage: boolean }) {
  const [removing, setRemoving] = useState<TeamMember | null>(null)

  return (
    <div className="space-y-4">
      {canManage && <AddMemberForm teamId={team.id} />}
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>Name</TableHead>
            <TableHead>Email</TableHead>
            <TableHead>Role</TableHead>
            {canManage && <TableHead className="w-0" />}
          </TableRow>
        </TableHeader>
        <TableBody>
          {team.members.map((member) => (
            <TableRow key={member.userId}>
              <TableCell className="font-medium">{member.fullName}</TableCell>
              <TableCell>{member.email}</TableCell>
              <TableCell>
                <Badge variant={member.role === 'OWNER' ? 'default' : 'secondary'}>
                  {roleLabel(member.role)}
                </Badge>
              </TableCell>
              {canManage && (
                <TableCell>
                  {member.role !== 'OWNER' && (
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Remove ${member.fullName}`}
                      onClick={() => setRemoving(member)}
                    >
                      Remove
                    </Button>
                  )}
                </TableCell>
              )}
            </TableRow>
          ))}
        </TableBody>
      </Table>
      {removing && (
        <RemoveMemberDialog teamId={team.id} member={removing} onClose={() => setRemoving(null)} />
      )}
    </div>
  )
}

function AddMemberForm({ teamId }: { teamId: string }) {
  const [email, setEmail] = useState('')
  const addMember = useAddMember(teamId)

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    addMember.mutate(email.trim(), {
      onSuccess: (member) => {
        toast.success(`${member.fullName} added`)
        setEmail('')
      },
    })
  }

  return (
    <form onSubmit={onSubmit} className="space-y-2">
      <Label htmlFor="member-email">Member email</Label>
      <div className="flex max-w-md gap-2">
        <Input
          id="member-email"
          type="email"
          placeholder="person@example.com"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          required
        />
        <Button type="submit" disabled={addMember.isPending}>
          Add member
        </Button>
      </div>
      <FormError error={addMember.error} />
    </form>
  )
}

function RemoveMemberDialog({
  teamId,
  member,
  onClose,
}: {
  teamId: string
  member: TeamMember
  onClose: () => void
}) {
  const removeMember = useRemoveMember(teamId)

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Remove {member.fullName}?</DialogTitle>
          <DialogDescription>
            They lose access to this team's alerts, incidents and playbooks.
          </DialogDescription>
        </DialogHeader>
        <FormError error={removeMember.error} />
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="destructive"
            disabled={removeMember.isPending}
            onClick={() =>
              removeMember.mutate(member.userId, {
                onSuccess: () => {
                  toast.success(`${member.fullName} removed`)
                  onClose()
                },
              })
            }
          >
            Remove
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
