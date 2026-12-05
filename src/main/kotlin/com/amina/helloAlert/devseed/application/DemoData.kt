package com.amina.helloAlert.devseed.application

import com.amina.helloAlert.oncall.application.SettingsDraft
import com.amina.helloAlert.servicecatalog.application.ServiceDraft
import java.time.DayOfWeek

/** The demo data set. Development only: every demo user shares the well-known [PASSWORD]. */
object DemoData {
    data class Person(
        val email: String,
        val fullName: String,
    )

    data class SamplePlaybook(
        val title: String,
        val serviceName: String,
        val markdown: String,
    )

    const val PASSWORD = "demo"
    const val TEAM_NAME = "Demo Payments"
    const val TEAM_DESCRIPTION = "Demo team created by the development seed. Owns the payment and checkout services."

    val OWNER = Person("olivia@helloalert.demo", "Olivia Owner")

    /** The first responder is put on call now. */
    val RESPONDERS =
        listOf(
            Person("riley@helloalert.demo", "Riley Responder"),
            Person("sam@helloalert.demo", "Sam Responder"),
        )

    /** Not a team member: reports alerts like anyone else in the company. */
    val REPORTER = Person("rita@helloalert.demo", "Rita Reporter")

    val ONCALL_SETTINGS = SettingsDraft("Europe/Berlin", DayOfWeek.MONDAY, "09:00", ackTimeoutMinutes = 5)

    const val PAYMENTS_API = "payments-api"
    const val CHECKOUT_WORKER = "checkout-worker"

    val SERVICES =
        listOf(
            ServiceDraft(PAYMENTS_API, "Public API that authorizes and captures card payments.", null),
            ServiceDraft(CHECKOUT_WORKER, "Background worker that turns paid carts into orders.", null),
        )

    val PLAYBOOKS =
        listOf(
            SamplePlaybook(
                title = "Payments API: elevated 5xx errors",
                serviceName = PAYMENTS_API,
                markdown =
                    """
                    Use this playbook when the payments API returns 5xx errors or payment requests time out.
                    Replace the placeholders in angle brackets before running a command.

                    ## Check the pods

                    Look for pods that are crash-looping, not ready, or restarted recently.

                    ```bash
                    kubectl --context <cluster> -n payments get pods -l app=payments-api -o wide
                    ```

                    ## Read recent error logs

                    Errors usually name the failing dependency (database, card network, fraud check).

                    ```bash
                    kubectl --context <cluster> -n payments logs deploy/payments-api --since=15m | grep -iE "error|exception"
                    ```

                    ## Check database connections

                    A full connection pool shows up as many `active` or `idle in transaction` sessions.

                    ```bash
                    psql -h <db_host> -d payments -c "select state, count(*) from pg_stat_activity group by state"
                    ```

                    ## Roll back the last deploy

                    If the errors started right after a deploy, roll back to the previous revision and keep watching the error rate.

                    ```bash
                    kubectl --context <cluster> -n payments rollout history deploy/payments-api
                    kubectl --context <cluster> -n payments rollout undo deploy/payments-api --to-revision=<revision>
                    ```
                    """.trimIndent(),
            ),
            SamplePlaybook(
                title = "Checkout worker: order queue backlog",
                serviceName = CHECKOUT_WORKER,
                markdown =
                    """
                    Use this playbook when paid carts are not turning into orders and the checkout queue keeps growing.

                    ## Check the queue depth

                    ```bash
                    rabbitmqctl -n <rabbit_node> list_queues name messages consumers | grep checkout
                    ```

                    ## Check the workers

                    ```bash
                    kubectl --context <cluster> -n checkout get pods -l app=checkout-worker
                    kubectl --context <cluster> -n checkout logs deploy/checkout-worker --since=10m | tail -n 100
                    ```

                    ## Scale out the workers

                    Scale out when the workers are healthy but cannot keep up. Do not go above the database's connection budget.

                    ```bash
                    kubectl --context <cluster> -n checkout scale deploy/checkout-worker --replicas=<replicas>
                    ```

                    ## Park a poison message

                    If one message fails over and over, move it to the parking queue so the rest can flow.

                    ```bash
                    rabbitmqadmin -N <rabbit_node> get queue=checkout.orders ackmode=reject_requeue_false
                    ```
                    """.trimIndent(),
            ),
        )
}
