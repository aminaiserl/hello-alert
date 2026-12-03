import { useState } from 'react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { useTransferOwnership, type User } from './api'
import { FormError } from './FormError'
import { UserPicker } from './UserPicker'

export function TransferOwnershipDialog({ teamId }: { teamId: string }) {
  const [open, setOpen] = useState(false)
  const [target, setTarget] = useState<User | null>(null)
  const transfer = useTransferOwnership(teamId)

  function onOpenChange(next: boolean) {
    setOpen(next)
    if (!next) {
      setTarget(null)
      transfer.reset()
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogTrigger asChild>
        <Button variant="outline">Transfer ownership</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Transfer ownership</DialogTitle>
          <DialogDescription>
            The current owner stays in the team as a responder. The new owner is added if needed.
          </DialogDescription>
        </DialogHeader>
        <UserPicker value={target} onChange={setTarget} />
        <FormError error={transfer.error} />
        <DialogFooter>
          <Button
            disabled={!target || transfer.isPending}
            onClick={() =>
              target &&
              transfer.mutate(target.id, {
                onSuccess: () => {
                  toast.success(`${target.fullName} is now the owner`)
                  onOpenChange(false)
                },
              })
            }
          >
            Transfer
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
