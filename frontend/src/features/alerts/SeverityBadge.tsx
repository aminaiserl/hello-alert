import { cn } from '@/lib/utils'
import { severityLabel } from './api'

const SEVERITY_CLASSES: Record<number, string> = {
  1: 'bg-sev-critical/15 text-sev-critical border-sev-critical/30',
  2: 'bg-sev-high/15 text-sev-high border-sev-high/30',
  3: 'bg-sev-moderate/15 text-sev-moderate border-sev-moderate/30',
}

/** "SEV1 Critical" style badge shared by alerts and incidents. */
export function SeverityBadge({ severity, className }: { severity: number; className?: string }) {
  return (
    <span
      className={cn(
        'inline-flex shrink-0 items-center rounded-md border px-2 py-0.5 text-xs font-medium whitespace-nowrap',
        SEVERITY_CLASSES[severity],
        className,
      )}
    >
      SEV{severity} {severityLabel(severity)}
    </span>
  )
}

/** Small neutral badge for a lifecycle status. */
export function StatusBadge({
  label,
  tone = 'default',
}: {
  label: string
  tone?: 'default' | 'muted' | 'warning'
}) {
  return (
    <span
      className={cn(
        'inline-flex shrink-0 items-center rounded-md border px-2 py-0.5 text-xs font-medium whitespace-nowrap',
        tone === 'muted' && 'text-muted-foreground',
        tone === 'warning' && 'border-sev-high/40 text-sev-high',
      )}
    >
      {label}
    </span>
  )
}
