import { useState, type FormEvent } from 'react'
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
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { ServicePicker } from '@/features/servicecatalog'
import { alertErrorMessage, SEVERITIES, useCreateAlert } from './api'

/** "Report alert" form: anyone picks a service; its owning team's on-call responder is notified. */
export function ReportAlertDialog() {
  const [open, setOpen] = useState(false)
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [serviceId, setServiceId] = useState<string | null>(null)
  const [severity, setSeverity] = useState(2)
  const createAlert = useCreateAlert()

  function reset() {
    setTitle('')
    setDescription('')
    setServiceId(null)
    setSeverity(2)
    createAlert.reset()
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (!serviceId) return
    createAlert.mutate(
      { title, description, serviceId, severity },
      {
        onSuccess: (alert) => {
          toast.success(
            alert.routingState === 'NEEDS_ATTENTION'
              ? `Alert reported. Nobody is on call, so every member of ${alert.teamName} was notified.`
              : `Alert reported to ${alert.teamName}`,
          )
          setOpen(false)
          reset()
        },
      },
    )
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (!next) reset()
      }}
    >
      <DialogTrigger asChild>
        <Button>Report alert</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>Report alert</DialogTitle>
            <DialogDescription>
              The service's team is notified through its on-call responder.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="alert-title">Title</Label>
            <Input
              id="alert-title"
              value={title}
              maxLength={200}
              onChange={(e) => setTitle(e.target.value)}
              required
            />
          </div>
          <div className="space-y-2">
            <Label htmlFor="alert-service">Service</Label>
            <ServicePicker id="alert-service" value={serviceId} onChange={setServiceId} />
          </div>
          <fieldset className="space-y-2">
            <legend className="text-sm font-medium">Severity</legend>
            {SEVERITIES.map((s) => (
              <label key={s.value} className="flex items-start gap-2 text-sm">
                <input
                  type="radio"
                  name="alert-severity"
                  className="mt-1"
                  checked={severity === s.value}
                  onChange={() => setSeverity(s.value)}
                />
                <span>
                  <span className="font-medium">
                    SEV{s.value} {s.label}
                  </span>
                  <span className="block text-xs text-muted-foreground">{s.hint}</span>
                </span>
              </label>
            ))}
          </fieldset>
          <div className="space-y-2">
            <Label htmlFor="alert-description">Description</Label>
            <Textarea
              id="alert-description"
              value={description}
              maxLength={10000}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>
          {createAlert.isError && (
            <p role="alert" className="text-sm text-destructive">
              {alertErrorMessage(createAlert.error)}
            </p>
          )}
          <DialogFooter>
            <Button type="submit" disabled={createAlert.isPending || !serviceId || !title.trim()}>
              Report
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
