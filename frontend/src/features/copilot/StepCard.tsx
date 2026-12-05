import { Copy } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import { commandParts, CONFIDENCE_LABELS, OUTCOME_LABELS, type CopilotStep, type StepOutcome } from './api'
import { OutcomeDialog } from './OutcomeDialog'

const CONFIDENCE_STYLES: Record<CopilotStep['confidence'], string> = {
  HIGH: 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400',
  MEDIUM: 'bg-amber-500/15 text-amber-700 dark:text-amber-400',
  LOW: 'bg-muted text-muted-foreground',
}

const OUTCOME_STYLES: Record<StepOutcome, string> = {
  RAN: 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400',
  FAILED: 'bg-sev-critical/15 text-sev-critical',
  SKIPPED: 'bg-muted text-muted-foreground',
}

export function OutcomeBadge({ outcome }: { outcome: StepOutcome }) {
  return (
    <Badge variant="outline" className={cn('border-transparent', OUTCOME_STYLES[outcome])}>
      {OUTCOME_LABELS[outcome]}
    </Badge>
  )
}

/** The command exactly as rendered by the server, with unfilled placeholders highlighted. */
function CommandBlock({ command, unfilled }: { command: string; unfilled: string[] }) {
  return (
    <pre className="overflow-x-auto rounded-md bg-muted p-2 font-mono text-xs whitespace-pre-wrap">
      <code>
        {commandParts(command, unfilled).map((part, index) =>
          part.placeholder ? (
            <mark
              key={index}
              title="Fill this in before running"
              className="rounded bg-amber-300/60 px-0.5 text-foreground dark:bg-amber-500/40"
            >
              {part.text}
            </mark>
          ) : (
            <span key={index}>{part.text}</span>
          ),
        )}
      </code>
    </pre>
  )
}

/** One suggested step: command with Copy, rationale, confidence, source link and outcome actions. */
export function StepCard({ incidentId, step }: { incidentId: string; step: CopilotStep }) {
  const [outcome, setOutcome] = useState<StepOutcome | null>(null)
  const titleId = `copilot-step-${step.id}`

  async function copy(command: string) {
    try {
      await navigator.clipboard.writeText(command)
      toast.success('Command copied')
    } catch {
      toast.error('Could not copy the command')
    }
  }

  return (
    <article aria-labelledby={titleId} className="space-y-2 rounded-lg border p-3 text-sm">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <h3 id={titleId} className="font-medium">
          {`Step ${step.position}: ${step.sectionHeading}`}
        </h3>
        <Badge variant="outline" className={cn('border-transparent', CONFIDENCE_STYLES[step.confidence])}>
          {CONFIDENCE_LABELS[step.confidence]}
        </Badge>
      </div>
      {step.command && (
        <div className="relative space-y-1">
          <CommandBlock command={step.command} unfilled={step.unfilledPlaceholders} />
          <Button
            variant="outline"
            size="sm"
            onClick={() => void copy(step.command!)}
            aria-label="Copy command"
          >
            <Copy className="size-3" /> Copy
          </Button>
        </div>
      )}
      {step.rationale && <p>{step.rationale}</p>}
      {step.expectedOutcome && (
        <p className="text-muted-foreground">
          <span className="font-medium">Expected: </span>
          {step.expectedOutcome}
        </p>
      )}
      {step.unknowns.length > 0 && (
        <p className="text-xs text-muted-foreground">Unknown: {step.unknowns.join(', ')}</p>
      )}
      <p className="text-xs">
        <Link to={`/playbooks/${step.playbookId}#${step.sectionId}`} className="text-primary hover:underline">
          {`${step.playbookTitle} › ${step.sectionHeading}`}
        </Link>
      </p>
      {step.outcome ? (
        <div className="space-y-1 rounded-md bg-muted/50 p-2">
          <div className="flex items-center gap-2">
            <OutcomeBadge outcome={step.outcome.outcome} />
            <span className="text-xs text-muted-foreground">
              {`${OUTCOME_LABELS[step.outcome.outcome]} by ${step.outcome.recordedBy.fullName ?? 'a former member'}`}
            </span>
          </div>
          {step.outcome.note && <p className="text-xs">{step.outcome.note}</p>}
          {step.outcome.output && (
            <pre className="max-h-40 overflow-auto rounded bg-muted p-2 font-mono text-xs whitespace-pre-wrap">
              {step.outcome.output}
            </pre>
          )}
        </div>
      ) : (
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => setOutcome('RAN')}>
            Ran
          </Button>
          <Button size="sm" variant="outline" onClick={() => setOutcome('FAILED')}>
            Failed
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setOutcome('SKIPPED')}>
            Skip
          </Button>
        </div>
      )}
      <OutcomeDialog incidentId={incidentId} step={step} outcome={outcome} onClose={() => setOutcome(null)} />
    </article>
  )
}
