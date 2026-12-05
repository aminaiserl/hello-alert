import { useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import {
  copilotErrorMessage,
  MAX_NOTE_LENGTH,
  MAX_OUTPUT_BYTES,
  OUTCOME_LABELS,
  useRecordOutcome,
  type CopilotStep,
  type StepOutcome,
} from './api'

const TITLES: Record<StepOutcome, string> = {
  RAN: 'Mark step as ran',
  FAILED: 'Mark step as failed',
  SKIPPED: 'Skip step',
}

/** Records a step outcome with an optional note (and pasted output for a failed step). */
export function OutcomeDialog({
  incidentId,
  step,
  outcome,
  onClose,
}: {
  incidentId: string
  step: CopilotStep
  outcome: StepOutcome | null
  onClose: () => void
}) {
  const [output, setOutput] = useState('')
  const [note, setNote] = useState('')
  const record = useRecordOutcome(incidentId)
  const outputTooLong = new TextEncoder().encode(output).length > MAX_OUTPUT_BYTES

  function close() {
    setOutput('')
    setNote('')
    record.reset()
    onClose()
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (!outcome || outputTooLong) return
    record.mutate(
      {
        stepId: step.id,
        outcome,
        ...(outcome === 'FAILED' && output.trim() ? { output } : {}),
        ...(note.trim() ? { note: note.trim() } : {}),
      },
      {
        onSuccess: () => {
          toast.success(`Step recorded as ${OUTCOME_LABELS[outcome].toLowerCase()}`)
          close()
        },
      },
    )
  }

  return (
    <Dialog open={outcome !== null} onOpenChange={(open) => !open && close()}>
      <DialogContent>
        <form onSubmit={onSubmit} className="space-y-4">
          <DialogHeader>
            <DialogTitle>{outcome ? TITLES[outcome] : ''}</DialogTitle>
            <DialogDescription>
              {step.sectionHeading}. The outcome is added to the incident timeline.
            </DialogDescription>
          </DialogHeader>
          {outcome === 'FAILED' && (
            <div className="space-y-1">
              <Label htmlFor="copilot-output">Output (optional)</Label>
              <Textarea
                id="copilot-output"
                value={output}
                onChange={(e) => setOutput(e.target.value)}
                className="font-mono text-xs"
                rows={6}
              />
              {outputTooLong && <p className="text-xs text-destructive">Output is limited to 20 KB.</p>}
            </div>
          )}
          <div className="space-y-1">
            <Label htmlFor="copilot-note">Note (optional)</Label>
            <Textarea
              id="copilot-note"
              value={note}
              maxLength={MAX_NOTE_LENGTH}
              onChange={(e) => setNote(e.target.value)}
              rows={3}
            />
          </div>
          {record.isError && (
            <Alert variant="destructive">
              <AlertDescription>{copilotErrorMessage(record.error)}</AlertDescription>
            </Alert>
          )}
          <DialogFooter>
            <Button type="button" variant="outline" onClick={close}>
              Cancel
            </Button>
            <Button type="submit" disabled={record.isPending || outputTooLong}>
              Save outcome
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
