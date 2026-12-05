import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiRequestError, unwrap, type Schemas } from '@/api/client'

export type Alert = Schemas['Alert']
export type AlertDetail = Schemas['AlertDetail']
export type AlertEvent = Schemas['AlertEvent']
export type AlertStatus = Schemas['AlertStatus']
export type CreateAlertRequest = Schemas['CreateAlertRequest']
export type Notification = Schemas['Notification']
export type NotificationList = Schemas['NotificationList']

export interface AlertFilters {
  teamId: string
  status: AlertStatus | ''
  severity: string
  mine: boolean
}

export const alertKeys = {
  all: ['alerts'] as const,
  list: (filters: AlertFilters) => ['alerts', 'list', filters] as const,
  detail: (alertId: string) => ['alerts', 'detail', alertId] as const,
}

export const notificationKeys = {
  all: ['alerts', 'notifications'] as const,
}

/** How often the bell polls the inbox. */
export const NOTIFICATION_POLL_MS = 10_000

export const SEVERITIES = [
  { value: 1, label: 'Critical', hint: 'Broad or critical customer impact, or a core service is down' },
  { value: 2, label: 'High', hint: 'A major feature is degraded for multiple users' },
  { value: 3, label: 'Moderate', hint: 'Limited impact or a workaround exists' },
] as const

export function severityLabel(severity: number): string {
  return SEVERITIES.find((s) => s.value === severity)?.label ?? `SEV${severity}`
}

export const ALERT_STATUS_LABELS: Record<AlertStatus, string> = {
  CREATED: 'Created',
  ACKNOWLEDGED: 'Acknowledged',
  RESOLVED: 'Resolved',
  CLOSED: 'Closed',
}

export function useAlerts(filters: AlertFilters) {
  return useQuery({
    queryKey: alertKeys.list(filters),
    queryFn: () =>
      unwrap(
        api.GET('/api/v1/alerts', {
          params: {
            query: {
              ...(filters.teamId ? { teamId: filters.teamId } : {}),
              ...(filters.status ? { status: filters.status } : {}),
              ...(filters.severity ? { severity: Number(filters.severity) } : {}),
              ...(filters.mine ? { mine: true } : {}),
            },
          },
        }),
      ),
  })
}

export function useAlert(alertId: string) {
  return useQuery({
    queryKey: alertKeys.detail(alertId),
    queryFn: () => unwrap(api.GET('/api/v1/alerts/{alertId}', { params: { path: { alertId } } })),
  })
}

function useAlertMutation<TVariables, TResult>(mutationFn: (variables: TVariables) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: alertKeys.all }),
  })
}

export function useCreateAlert() {
  return useAlertMutation((body: CreateAlertRequest) => unwrap(api.POST('/api/v1/alerts', { body })))
}

export type AlertAction = 'acknowledge' | 'resolve' | 'close'

export function useAlertAction() {
  return useAlertMutation(({ alertId, action }: { alertId: string; action: AlertAction }) => {
    const params = { params: { path: { alertId } } }
    switch (action) {
      case 'acknowledge':
        return unwrap(api.POST('/api/v1/alerts/{alertId}/acknowledge', params))
      case 'resolve':
        return unwrap(api.POST('/api/v1/alerts/{alertId}/resolve', params))
      case 'close':
        return unwrap(api.POST('/api/v1/alerts/{alertId}/close', params))
    }
  })
}

export function useChangeAlertSeverity() {
  return useAlertMutation(
    ({ alertId, severity, reason }: { alertId: string; severity: number; reason: string }) =>
      unwrap(
        api.POST('/api/v1/alerts/{alertId}/severity', {
          params: { path: { alertId } },
          body: { severity, reason },
        }),
      ),
  )
}

export function useNotifications() {
  return useQuery({
    queryKey: notificationKeys.all,
    queryFn: () => unwrap(api.GET('/api/v1/notifications')),
    refetchInterval: NOTIFICATION_POLL_MS,
  })
}

export function useMarkNotificationRead() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (notificationId: string) =>
      unwrap(
        api.POST('/api/v1/notifications/{notificationId}/read', { params: { path: { notificationId } } }),
      ),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationKeys.all }),
  })
}

export function useMarkAllNotificationsRead() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => unwrap(api.POST('/api/v1/notifications/read-all')),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationKeys.all }),
  })
}

const ERROR_MESSAGES: Record<string, string> = {
  ALERT_NOT_FOUND: 'This alert no longer exists.',
  ILLEGAL_ALERT_TRANSITION: 'The alert changed in the meantime. Reload and try again.',
  ALERT_CLOSED: 'The alert is closed.',
  ALERT_CHANGED: 'The alert changed in the meantime. Reload and try again.',
  NOT_A_TEAM_MEMBER: "Only members of the alert's team can do this.",
  NOTIFICATION_NOT_FOUND: 'This notification no longer exists.',
}

/** A user-facing message for a failed alerts request. */
export function alertErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (error.code === 'INVALID_ALERT' || error.code === 'INVALID_SEVERITY_CHANGE') return error.message
    return ERROR_MESSAGES[error.code] ?? 'Something went wrong. Please try again.'
  }
  return 'Something went wrong. Please try again.'
}
