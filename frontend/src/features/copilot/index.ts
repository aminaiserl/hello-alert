import type { FeatureModule } from '@/app/feature'

export { CopilotPanel } from './CopilotPanel'

/** Owned by the `copilot` module. The copilot lives inside the incident page; it has no routes of its own yet. */
export const copilotFeature: FeatureModule = { routes: [], nav: [] }
