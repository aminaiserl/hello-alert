import { Bell } from 'lucide-react'
import { Button } from '@/components/ui/button'

/** In-app notifications entry point rendered in the top bar (owned by the `alerts` module). */
export function NotificationBell() {
  return (
    <Button variant="ghost" size="icon" aria-label="Notifications">
      <Bell className="size-4" />
    </Button>
  )
}
