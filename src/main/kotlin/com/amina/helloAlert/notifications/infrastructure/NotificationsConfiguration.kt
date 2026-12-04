package com.amina.helloAlert.notifications.infrastructure

import com.amina.helloAlert.notifications.application.NotificationInbox
import com.amina.helloAlert.notifications.application.NotificationStore
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class NotificationsConfiguration {
    /** Also the module's public `Notifier` bean. */
    @Bean
    fun notificationInbox(
        store: NotificationStore,
        clock: Clock,
    ): NotificationInbox = NotificationInbox(store, clock)
}
