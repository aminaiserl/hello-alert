/**
 * Runbook copilot panel embedded in the incident detail page (owned by the `copilot` module).
 * Contract: rendered by the incidents feature as <CopilotPanel incidentId=... teamId=... />.
 */
export function CopilotPanel({ incidentId }: { incidentId: string; teamId: string }) {
  return (
    <div
      className="rounded-lg border border-dashed p-4 text-sm text-muted-foreground"
      data-incident={incidentId}
    >
      Runbook copilot is not available yet.
    </div>
  )
}
