import { alertsFeature } from '@/features/alerts'
import { copilotFeature } from '@/features/copilot'
import { identityFeature } from '@/features/identity'
import { incidentsFeature } from '@/features/incidents'
import { knowledgeFeature } from '@/features/knowledge'
import { oncallFeature } from '@/features/oncall'
import { postmortemFeature } from '@/features/postmortem'
import { servicecatalogFeature } from '@/features/servicecatalog'
import type { FeatureModule } from './feature'

export const features: FeatureModule[] = [
  alertsFeature,
  incidentsFeature,
  identityFeature,
  servicecatalogFeature,
  oncallFeature,
  knowledgeFeature,
  copilotFeature,
  postmortemFeature,
]
