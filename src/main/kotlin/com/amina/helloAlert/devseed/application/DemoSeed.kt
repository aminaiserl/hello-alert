package com.amina.helloAlert.devseed.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.CreateUserCommand
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserAccount
import com.amina.helloAlert.identity.application.UserManagement
import com.amina.helloAlert.knowledge.application.PlaybookDraft
import com.amina.helloAlert.knowledge.application.PlaybookLibrary
import com.amina.helloAlert.knowledge.domain.Playbook
import com.amina.helloAlert.oncall.application.OnCallAssignment
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.oncall.application.OverrideDraft
import com.amina.helloAlert.oncall.application.RotationDraft
import com.amina.helloAlert.servicecatalog.application.ServiceCatalog
import com.amina.helloAlert.servicecatalog.application.ServiceDraft
import com.amina.helloAlert.servicecatalog.domain.Service
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.CreateTeamWithOwnerCommand
import com.amina.helloAlert.teams.application.ExistingOwner
import com.amina.helloAlert.teams.application.TeamMembership
import com.amina.helloAlert.teams.application.TeamQueries
import java.time.Clock
import java.time.Duration
import java.util.UUID

enum class DemoRole { OWNER, RESPONDER, REPORTER }

data class DemoUser(
    val account: UserAccount,
    val role: DemoRole,
)

data class DemoTeam(
    val id: UUID,
    val name: String,
)

data class SeededDemo(
    val team: DemoTeam,
    /** The shared password of every demo user (development data only). */
    val password: String,
    val users: List<DemoUser>,
    val services: List<Service>,
    val playbooks: List<Playbook>,
    val onCallUser: UserAccount,
    val onCall: OnCallAssignment,
)

/**
 * Creates (or finds) the demo data through the modules' own use cases, so every rule and side effect
 * (password hashing, indexing playbooks, validation) applies. Idempotent: existing records are found by
 * their natural key (email, team name, service name, playbook title) and reused; demo passwords are reset.
 * Only wired with the `dev` Spring profile.
 */
class DemoSeed(
    private val users: UserManagement,
    private val createTeam: CreateTeamWithOwner,
    private val teams: TeamQueries,
    private val membership: TeamMembership,
    private val services: ServiceCatalog,
    private val oncall: OnCallScheduling,
    private val playbooks: PlaybookLibrary,
    private val authorization: TeamAuthorization,
    private val clock: Clock,
) {
    @Synchronized
    fun seed(actor: Actor): SeededDemo {
        authorization.requireAdmin(actor)
        val owner = user(actor, DemoData.OWNER)
        val responders = DemoData.RESPONDERS.map { user(actor, it) }
        val reporter = user(actor, DemoData.REPORTER)

        val team = team(actor, owner)
        val memberIds =
            teams
                .get(actor, team.id)
                .members
                .map { it.userId }
                .toSet()
        responders.filter { it.id !in memberIds }.forEach { membership.addMember(actor, team.id, it.email) }

        val seededServices = DemoData.SERVICES.map { service(actor, team.id, it) }
        val serviceIds = seededServices.associate { it.name to it.id }
        val seededPlaybooks = DemoData.PLAYBOOKS.map { playbook(actor, team.id, it, serviceIds.getValue(it.serviceName)) }

        val onCallUser = responders.first()
        val onCall = ensureOnCall(actor, team.id, onCallUser.id, responders.map { it.id })

        return SeededDemo(
            team = team,
            password = DemoData.PASSWORD,
            users =
                listOf(DemoUser(owner, DemoRole.OWNER)) +
                    responders.map { DemoUser(it, DemoRole.RESPONDER) } +
                    DemoUser(reporter, DemoRole.REPORTER),
            services = seededServices,
            playbooks = seededPlaybooks,
            onCallUser = onCallUser,
            onCall = onCall,
        )
    }

    private fun user(
        actor: Actor,
        person: DemoData.Person,
    ): UserAccount {
        val existing = users.list(actor, person.email, 0, UserManagement.MAX_PAGE_SIZE).items.firstOrNull { it.email == person.email }
        if (existing == null) return users.create(actor, CreateUserCommand(person.email, person.fullName, DemoData.PASSWORD))
        users.resetPassword(actor, existing.id, DemoData.PASSWORD)
        return existing
    }

    private fun team(
        actor: Actor,
        owner: UserAccount,
    ): DemoTeam {
        teams.list(actor).firstOrNull { it.team.name == DemoData.TEAM_NAME }?.let { return DemoTeam(it.team.id, it.team.name) }
        val created =
            createTeam.execute(actor, CreateTeamWithOwnerCommand(DemoData.TEAM_NAME, DemoData.TEAM_DESCRIPTION, ExistingOwner(owner.id)))
        return DemoTeam(created.team.id, created.team.name)
    }

    private fun service(
        actor: Actor,
        teamId: UUID,
        draft: ServiceDraft,
    ): Service =
        services.list(actor, teamId, null).firstOrNull { it.service.name.equals(draft.name, ignoreCase = true) }?.service
            ?: services.create(actor, teamId, draft).service

    private fun playbook(
        actor: Actor,
        teamId: UUID,
        sample: DemoData.SamplePlaybook,
        serviceId: UUID,
    ): Playbook =
        playbooks.list(actor, teamId, null).firstOrNull { it.title == sample.title }
            ?: playbooks.create(actor, teamId, PlaybookDraft(sample.title, sample.markdown, setOf(serviceId)))

    /**
     * Settings and the rotation are only set when missing. The rotation starts at the latest handoff, so the
     * first responder holds the current shift; if the rotation has since moved on, an override puts them back.
     */
    private fun ensureOnCall(
        actor: Actor,
        teamId: UUID,
        userId: UUID,
        rotation: List<UUID>,
    ): OnCallAssignment {
        if (!oncall.settings(actor, teamId).configured) oncall.updateSettings(actor, teamId, DemoData.ONCALL_SETTINGS)
        val now = clock.instant()
        if (oncall.rotation(actor, teamId).entries.isEmpty()) {
            val start = oncall.settings(teamId).handoff().latestDateAtOrBefore(now)
            oncall.updateRotation(actor, teamId, RotationDraft(rotation, start))
        }
        val current = oncall.currentResponder(teamId, now)
        if (current?.userId == userId) return current
        oncall.createOverride(actor, teamId, OverrideDraft(userId, now, now.plus(OVERRIDE_LENGTH)))
        return checkNotNull(oncall.currentResponder(teamId, now)) { "The demo override does not cover now" }
    }

    private companion object {
        val OVERRIDE_LENGTH: Duration = Duration.ofDays(7)
    }
}
