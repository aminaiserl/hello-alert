import { Sparkles } from 'lucide-react'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { copilotErrorMessage, useSuggestionHistory, useSuggestSteps, type SuggestionSet } from './api'
import { OutcomeBadge, StepCard } from './StepCard'

function formatTime(iso: string) {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}

/**
 * Runbook copilot panel embedded in the incident detail page (owned by the `copilot` module).
 * Contract: rendered by the incidents feature as <CopilotPanel incidentId=... teamId=... />.
 * Commands always come from the team's playbooks; the engineer copies and runs them and records the outcome.
 */
export function CopilotPanel({ incidentId }: { incidentId: string; teamId: string }) {
  const history = useSuggestionHistory(incidentId)
  const suggest = useSuggestSteps(incidentId)
  const [latest, ...earlier] = history.data ?? []

  return (
    <div className="space-y-3">
      <Button onClick={() => suggest.mutate()} disabled={suggest.isPending} size="sm">
        <Sparkles className="size-4" /> {suggest.isPending ? 'Suggesting…' : 'Suggest next steps'}
      </Button>
      {suggest.isError && (
        <Alert variant="destructive">
          <AlertDescription>{copilotErrorMessage(suggest.error)}</AlertDescription>
        </Alert>
      )}
      {history.isPending && <Skeleton className="h-24 w-full" />}
      {history.isError && (
        <Alert variant="destructive">
          <AlertDescription>{copilotErrorMessage(history.error)}</AlertDescription>
        </Alert>
      )}
      {history.isSuccess && !latest && (
        <p className="text-sm text-muted-foreground">
          Ask for next steps from your team&apos;s playbooks. Commands are never run for you.
        </p>
      )}
      {latest && <LatestSet incidentId={incidentId} set={latest} />}
      {earlier.length > 0 && <EarlierSets sets={earlier} />}
    </div>
  )
}

function LatestSet({ incidentId, set }: { incidentId: string; set: SuggestionSet }) {
  return (
    <div className="space-y-2">
      <p className="text-xs text-muted-foreground">
        {`Suggested ${formatTime(set.createdAt)} for ${set.createdBy.fullName ?? 'a former member'}`}
      </p>
      {set.notice && (
        <Alert>
          <AlertDescription>{set.notice}</AlertDescription>
        </Alert>
      )}
      {set.steps.map((step) => (
        <StepCard key={step.id} incidentId={incidentId} step={step} />
      ))}
    </div>
  )
}

function EarlierSets({ sets }: { sets: SuggestionSet[] }) {
  return (
    <section aria-labelledby="copilot-earlier" className="space-y-2 border-t pt-3">
      <h3 id="copilot-earlier" className="text-sm font-medium">
        Earlier suggestions
      </h3>
      {sets.map((set) => (
        <div key={set.id} className="space-y-1 text-sm">
          <p className="text-xs text-muted-foreground">
            {formatTime(set.createdAt)}
            {set.mode === 'FALLBACK' ? ' · without AI' : ''}
          </p>
          <ul className="space-y-1">
            {set.steps.map((step) => (
              <li key={step.id} className="flex items-center justify-between gap-2">
                <span>{step.sectionHeading}</span>
                {step.outcome ? (
                  <OutcomeBadge outcome={step.outcome.outcome} />
                ) : (
                  <span className="text-xs text-muted-foreground">No outcome</span>
                )}
              </li>
            ))}
          </ul>
        </div>
      ))}
    </section>
  )
}
