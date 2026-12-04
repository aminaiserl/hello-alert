import { useId, type ReactNode } from 'react'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { oncallErrorMessage } from './api'

export const nativeSelectClass =
  'h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm shadow-xs outline-none focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50 dark:bg-input/30'

/** A titled page region (exposed to assistive tech as a landmark named by its title). */
export function Section({
  title,
  description,
  children,
  className = '',
}: {
  title: string
  description?: ReactNode
  children: ReactNode
  className?: string
}) {
  const id = useId()
  return (
    <section aria-labelledby={id} className={`rounded-lg border p-4 ${className}`}>
      <div className="mb-3 space-y-1">
        <h2 id={id} className="text-base font-semibold">
          {title}
        </h2>
        {description && <p className="text-sm text-muted-foreground">{description}</p>}
      </div>
      {children}
    </section>
  )
}

export function ErrorAlert({ error }: { error: unknown }) {
  if (!error) return null
  return (
    <Alert variant="destructive">
      <AlertDescription>{oncallErrorMessage(error)}</AlertDescription>
    </Alert>
  )
}

export const DAYS = [
  ['MONDAY', 'Monday'],
  ['TUESDAY', 'Tuesday'],
  ['WEDNESDAY', 'Wednesday'],
  ['THURSDAY', 'Thursday'],
  ['FRIDAY', 'Friday'],
  ['SATURDAY', 'Saturday'],
  ['SUNDAY', 'Sunday'],
] as const

export function dayLabel(day: string) {
  return DAYS.find(([value]) => value === day)?.[1] ?? day
}
