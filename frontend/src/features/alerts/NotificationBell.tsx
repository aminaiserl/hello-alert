import { Bell } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import { cn } from '@/lib/utils'
import {
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
  useNotifications,
  type Notification,
} from './api'
import { formatTime } from './teams'

/**
 * In-app notifications entry point rendered in the top bar (owned by the `alerts` module).
 * Polls the inbox every 10 seconds; opening a notification marks it read and shows its alert.
 */
export function NotificationBell() {
  const [open, setOpen] = useState(false)
  const inbox = useNotifications()
  const markRead = useMarkNotificationRead()
  const markAllRead = useMarkAllNotificationsRead()
  const navigate = useNavigate()
  const unread = inbox.data?.unreadCount ?? 0

  function openNotification(notification: Notification) {
    if (!notification.readAt) markRead.mutate(notification.id)
    setOpen(false)
    if (notification.incidentId) navigate(`/incidents/${notification.incidentId}`)
    else if (notification.alertId) navigate(`/alerts/${notification.alertId}`)
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          className="relative"
          aria-label={unread > 0 ? `Notifications, ${unread} unread` : 'Notifications'}
        >
          <Bell className="size-4" />
          {unread > 0 && (
            <span className="absolute -top-0.5 -right-0.5 min-w-4 rounded-full bg-sev-critical px-1 text-[10px] leading-4 font-semibold text-white">
              {unread > 99 ? '99+' : unread}
            </span>
          )}
        </Button>
      </PopoverTrigger>
      <PopoverContent align="end" className="w-96 p-0">
        <div className="flex items-center justify-between border-b px-4 py-2">
          <span className="text-sm font-medium">Notifications</span>
          {unread > 0 && (
            <Button variant="link" size="sm" className="h-auto p-0" onClick={() => markAllRead.mutate()}>
              Mark all read
            </Button>
          )}
        </div>
        {inbox.isError ? (
          <p className="px-4 py-6 text-center text-sm text-destructive">Could not load notifications.</p>
        ) : !inbox.data || inbox.data.items.length === 0 ? (
          <p className="px-4 py-6 text-center text-sm text-muted-foreground">
            {inbox.isPending ? 'Loading…' : 'Nothing new.'}
          </p>
        ) : (
          <ul className="max-h-96 overflow-auto py-1">
            {inbox.data.items.map((notification) => (
              <li key={notification.id}>
                <button
                  type="button"
                  className={cn(
                    'flex w-full flex-col items-start gap-0.5 px-4 py-2 text-left text-sm hover:bg-accent',
                    notification.readAt && 'text-muted-foreground',
                  )}
                  onClick={() => openNotification(notification)}
                >
                  <span className="flex items-center gap-2">
                    {!notification.readAt && (
                      <span aria-label="Unread" className="size-2 shrink-0 rounded-full bg-sev-critical" />
                    )}
                    <span className={cn(!notification.readAt && 'font-medium')}>{notification.title}</span>
                  </span>
                  <span className="text-xs text-muted-foreground">{formatTime(notification.createdAt)}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </PopoverContent>
    </Popover>
  )
}
