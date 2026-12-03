/**
 * Live postmortem draft panel embedded in the incident detail page (owned by the `postmortem` module).
 * Contract: rendered by the incidents feature as <IncidentPostmortemPanel incidentId=... teamId=... />.
 */
export function IncidentPostmortemPanel({ incidentId }: { incidentId: string; teamId: string }) {
  return (
    <div
      className="rounded-lg border border-dashed p-4 text-sm text-muted-foreground"
      data-incident={incidentId}
    >
      Postmortem draft is not available yet.
    </div>
  )
}
