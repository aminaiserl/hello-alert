import { lazy, Suspense, type ComponentProps, type ComponentType, type ReactElement } from 'react'
import { Skeleton } from '@/components/ui/skeleton'

/* eslint-disable @typescript-eslint/no-explicit-any -- component props are generic here */

/** A component loaded on first render (its code goes in a separate chunk), shown with [fallback] meanwhile. */
export function lazyComponent<T extends ComponentType<any>>(
  load: () => Promise<T>,
  fallback: ReactElement | null = null,
): ComponentType<ComponentProps<T>> {
  const Loaded = lazy(async () => ({ default: await load() }))
  return function LazyComponent(props: ComponentProps<T>) {
    return (
      <Suspense fallback={fallback}>
        <Loaded {...props} />
      </Suspense>
    )
  }
}

function PageFallback() {
  return (
    <div role="status" aria-label="Loading page" className="space-y-3">
      <Skeleton className="h-8 w-1/3" />
      <Skeleton className="h-32 w-full" />
    </div>
  )
}

/** A route element whose page is loaded on first visit, e.g. `lazyRoute(() => import('./Page').then((m) => m.Page))`. */
export function lazyRoute(load: () => Promise<ComponentType>): ReactElement {
  const Page = lazyComponent(load, <PageFallback />)
  return <Page />
}
