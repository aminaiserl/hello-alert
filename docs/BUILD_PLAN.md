# Build Plan — MVP Work Packages

Status: active, last updated 2026-12-05 (Waves A–C done). **Start with "Progress and how to resume" below.** This splits the MVP into work packages (WPs) that agents can build in parallel. Product rules live in `ARCHITECTURE_AND_STANDARDS.md`; this file adds the **contracts between modules**, the **ownership boundaries**, and the **order**. If a contract here is wrong, change it in this file in the same commit as the code.

## Progress and how to resume

### Done (all on `origin/main`, CI green)

| WP | Delivered | Notes for later work packages |
|---|---|---|
| 0 Foundation | CI, ktlint, Testcontainers, DB users and HTTP Basic auth, `TeamAccess`/`TeamAuthorization`, `/api/v1/me`, shared errors and correlation ids, LLM SPI with fallbacks, SPA shell | Also fixed pre-existing bugs: Flyway never ran on Boot 4 (now uses `spring-boot-starter-flyway`), and the Jackson Kotlin module was missing. |
| WP-A1 identity | Admin users API and page, team list/detail, membership add/remove, ownership transfer, `UserDirectory`. `POST /api/v1/teams` is admin-only again, and the per-controller error handler is gone. | `GET /api/v1/teams` returns every team to the admin and the caller's own teams (with `myRole`) to everyone else. Users-list paging is 0-based (size ≤ 100). Password rule: not blank. |
| WP-A2 servicecatalog | Services API (list/get for everyone; create/edit/archive for the owner; reassign for the admin), `ServiceDirectory`, Services page, `<ServicePicker value onChange id? disabled? placeholder? />` | `GET /api/v1/services` returns a plain array. `ServiceDirectory.find` ignores archived services, so add a lookup that includes archived ones if alert/incident history needs their names. |
| WP-A3 oncall | Team settings (IANA timezone, handoff day/time, ack timeout 1–60, default Monday 09:00 UTC / 10 min), ordered weekly rotation with start date, overrides, computed shifts, `OnCallDirectory`, On-call page (team picker, on call now, next 8 weeks, owner editors for rotation, overrides and settings) | Endpoints under `/api/v1/teams/{teamId}/oncall`: `GET/PUT settings`, `GET/PUT rotation`, `GET/POST overrides`, `DELETE overrides/{id}`, `GET shifts?from&to` (defaults to now + 56 days, max 90 days → 400 `INVALID_SHIFT_RANGE`), `GET current` (`{at, shift|null}`). The schedule is the pure `oncall.domain.OnCallSchedule`; shifts are never stored. A handoff time missing on a DST spring-forward day moves forward by the gap, and a repeated one uses its first occurrence. **For B1:** inject `OnCallDirectory` (the Spring bean is `OnCallScheduling`). `currentResponder(teamId, at)` returns null when there is no rotation, everyone left, or the team is unknown, which is when every member gets notified. Its `startsAt`/`endsAt` bound the current stretch, cut by overrides. `settings(teamId).ackTimeout` drives escalation. In unit tests, build `OnCallScheduling(InMemoryOnCallStore(), TeamAuthorization(teamAccess), teamAccess, InMemoryUsers(teamAccess), clock)` and seed it through `updateRotation`/`createOverride` with an admin `Actor`. Contract unchanged. |
| WP-A4 knowledge | Playbooks API (`GET/POST /api/v1/teams/{teamId}/playbooks`, `GET/PUT /api/v1/playbooks/{id}`, `POST …/{id}/archive`), `POST /api/v1/teams/{teamId}/knowledge/search`, Markdown parser, hybrid index (migration V400), `integrations/openai`, Playbooks list/viewer/editor pages. | Inject `KnowledgeRetriever`, `KnowledgeIndexer` (one bean, `KnowledgeBase`) and `PlaybookCatalog`; none of them checks permissions, so authorize the actor for the team first. Contracts are unchanged. Parser details: a non-blank preamble is section `s1` with `level = 0` and an empty heading (hits show the source title instead); commands come from every non-empty fenced block, numbered per section; `KnowledgeHit.excerpt` is at most `KnowledgeHit.MAX_EXCERPT_LENGTH` (2000) characters. Retrieval fuses vector and full-text ranks with RRF (k = 60) and multiplies the score by 1.5 when the source is tagged with `serviceId`; with no or failing embeddings it falls back to full text, and saving never fails because of embeddings. `KnowledgeIndexer.index` parses the Markdown with the same parser (postmortems get `#sN` sections too). OpenAI: `helloalert.llm.provider=openai`, `helloalert.llm.external-data-sharing-acknowledged=true` (startup fails otherwise), `OPENAI_API_KEY`, optional `helloalert.llm.openai.{chat-model,embedding-model,base-url,timeout,max-retries}`. The chat model uses Chat Completions with strict `json_schema`; callers must still validate the JSON. FE: link a section with `/playbooks/:id#sN`; `MarkdownView` is exported from `@/features/knowledge`. |
| WP-B1 alerts + notifications + incidents | Alerts API (`POST/GET /api/v1/alerts`, `GET /api/v1/alerts/{id}` with routing and audit history, `POST …/{id}/acknowledge`, `…/resolve`, `…/close`, `…/severity`), routing and DB-backed escalation (migration V500), notifications inbox (`GET /api/v1/notifications?unreadOnly`, `GET …/unread-count`, `POST …/{id}/read`, `POST …/read-all`; V501), incidents API (`GET/POST /api/v1/incidents` with `teamId`/`status`/`alertId` filters, `GET …/{id}`, `POST …/{id}/status`, `…/alerts`, `…/severity`, `…/notes`, `DELETE …/{id}/alerts/{alertId}`, `PUT …/{id}/commander`, `GET …/{id}/timeline`; V600), `@EnableScheduling` (on `AlertsConfiguration`), Alerts list/detail pages, Report alert dialog, `NotificationBell` (10 s polling), Incidents list/detail pages | **For C1/C2:** inject `IncidentReader` (bean `IncidentManagement`) and `IncidentTimeline` (bean `IncidentTimelineService`); neither checks permissions, so authorize the actor with `TeamAuthorization.requireMember(actor, view.teamId)` first. `IncidentTimeline.append` throws `IncidentNotFound` (404 `INCIDENT_NOT_FOUND`) for an unknown incident and `InvalidTimelineEntry` (400) for a blank type (max 60 chars) or summary; `list` returns an empty list for an unknown incident. `details` must be JSON-serializable (stored as JSONB, read back with Jackson: numbers come back as `Int`/`Long`/`Double`, lists as `List`). Entry types written by B1: `INCIDENT_OPENED`, `STATUS_CHANGED` (`details.from/to`), `ALERT_LINKED`/`ALERT_UNLINKED`/`ALERT_CLOSED` (`details.alertId`), `SEVERITY_CHANGED` (`details.from/to`, `reason` when set by hand), `COMMANDER_CHANGED`, `NOTE` (summary = first line, `details.text` = full note). Events (`incidents.application.events`) are published inside the writing transaction, so listen with `@TransactionalEventListener(phase = AFTER_COMMIT)`; `append` always runs in its own (or the caller's) transaction, so every append fires `IncidentTimelineChanged`, also when called by C1/C2. Unit tests: `incidents.infrastructure.InMemoryIncidents` is an in-memory `IncidentReader` + `IncidentTimeline` (seed with `add(teamId, …)` or `put(view)`; published events in `events`). Integration tests: `@IntegrationTest` now sets `helloalert.alerts.escalation.poller-enabled=false`; drive escalation with `Alerting.processDueEscalations()` built on your own clock. Decisions: alerts store the team and service names at report time (no `ServiceDirectory` change), so history shows archived or reassigned services. An alert belongs to at most one incident (`incident_alerts.alert_id` is unique; alert ids are not foreign keys). Closing an incident closes linked alerts from any state (`AlertDirectory.closeForIncident`), users close alerts only from RESOLVED. Unlinking the last alert is 409 `LAST_LINKED_ALERT`. `mine=true` on the alert list means reported by the caller. Reporters outside the team can read the alerts they reported. The FE alert detail finds the linked incident with `GET /api/v1/incidents?alertId=`. FE: `SeverityBadge`/`StatusBadge` are exported from `@/features/alerts`. |
| WP-B2 packaging + E2E | Multi-stage API `Dockerfile` (Gradle → JRE 21 alpine, non-root), `frontend/Dockerfile` (nginx-unprivileged serving the SPA with history fallback and proxying `/api/`), `compose.yaml` services `postgres`/`api`/`web` with health checks, Playwright in `frontend/e2e/` with a sign-in smoke test, CI job `e2e`, root `README.md`. | Run: `docker compose up -d --build --wait` (project name fixed to `helloalert`), then in `frontend/` `npm run e2e:install` once and `npm run e2e`. Ports: web 8081 (UI and `/api`), postgres 5432; the API's 8080 is not published, so `bootRun` can run alongside. Base URL `E2E_BASE_URL` (default `http://localhost:8081`), credentials `E2E_ADMIN_USERNAME`/`E2E_ADMIN_PASSWORD` (default admin/admin). Add specs under `frontend/e2e/tests/`; the config retries once and keeps traces on CI. The image builds skip tests. The demo seed is still open (Wave D). On this Mac the first API image build takes ~20 min (dependency download in a 2-CPU Docker VM). |
| WP-C1 copilot | `POST/GET /api/v1/incidents/{id}/copilot/suggestions` (suggest; history, newest first, at most 20 sets), `POST /api/v1/incidents/{id}/copilot/steps/{stepId}/outcome` (`{outcome: RAN\|FAILED\|SKIPPED, output?, note?}`), migration V700 (`copilot_suggestion_sets`, `copilot_steps`), `StepGuard` + `CommandTemplate` + `SecretRedactor`, `CopilotPanel` (step cards, Copy, highlighted placeholders, Ran/Failed/Skip dialog, fallback notice, earlier sets) | **For C2/Wave D:** each outcome appends `COPILOT_STEP_RAN`/`_FAILED`/`_SKIPPED` (actor = recorder, summary `Copilot step failed: <section heading>`) with `details` = `{suggestionSetId, stepId, playbookId, playbookTitle, sectionId, sectionHeading, commandId (null for a section-only step), command (rendered, null if none), note (null if none), hasOutput}`; ids are strings. The pasted output (FAILED only, ≤ 20 KB UTF-8) stays in `copilot_steps`, never on the timeline or in logs. Guard: the playbook must be an active playbook of the incident's team (`PlaybookCatalog.get`), the section and command must exist in it, otherwise the step is dropped; duplicates are dropped and at most 5 steps are kept; the command is the stored template with a single-pass substitution of safe values only, so the model's text never becomes a command (unknown fields such as `command` are ignored). Placeholder values must match `^[A-Za-z0-9._:/@=,+-]{1,200}$` **and must not start with `-`** (no option injection); otherwise the placeholder stays visible and is listed in `unfilledPlaceholders` and `unknowns`. Fallback (`mode: FALLBACK`, `fallbackReason` + `notice`): `LLM_UNAVAILABLE` (also any exception from the model), `INVALID_MODEL_OUTPUT` (not a JSON object with a `steps` array, or over 100 kB), `NO_VALID_STEPS` (nothing survived the guard) → the top retrieved playbook sections in rank order, one step per command (or one per section without commands), unfilled, `LOW`, at most 5; `NO_MATCHING_PLAYBOOKS` → no steps and the model is not called. Postmortem hits are context for the model only. The model gets incident/alert text, candidate sections with command ids/templates, and prior outcomes (note + last 1000 chars of output) as JSON in the user message, all passed through `SecretRedactor`; the retrieval query is redacted too. Closed incidents: suggesting and recording return 409 `INCIDENT_CLOSED`, history stays readable. An outcome is recorded once (409 `STEP_OUTCOME_ALREADY_RECORDED`); other codes: 404 `COPILOT_STEP_NOT_FOUND`, 400 `INVALID_STEP_OUTCOME`. FE query key `['copilot', 'history', incidentId]`; recording also invalidates `['incidents', 'timeline', incidentId]`. The incidents page test now checks the "Suggest next steps" button instead of the old placeholder text. |
| WP-C2 postmortem | Postmortem per incident (migration V800: `postmortems` with JSONB sections/approvals, `postmortem_regenerations` queue), debounced regeneration worker with structured LLM output, section editing, two-person approval, Markdown export, indexing on approval. Endpoints: `GET /api/v1/postmortems?teamId&status` (caller's teams, admin all, max 200), `GET /api/v1/incidents/{id}/postmortem` (creates the draft lazily), `PUT …/postmortem/sections/{summary\|customerImpact\|detection\|timeline\|response\|rootCause\|resolution\|followUps}` (`{version, content?, items?}`), `POST …/postmortem/approvals` (`{version}`), `GET …/postmortem.md` (`text/markdown`). FE: `IncidentPostmortemPanel` (also exported from `@/features/postmortem`), Postmortems page. | **Drafting:** `IncidentTimelineChanged`/`IncidentStatusChanged` (AFTER_COMMIT, written in a `REQUIRES_NEW` transaction, failures logged and swallowed) create the draft and mark the incident dirty. The worker (`helloalert.postmortem.regeneration.worker-enabled`, default true, off in `@IntegrationTest`; `poll-interval` PT5S, `debounce` PT10S, `lease` PT5M, `batch-size` 5; no `application.yaml` entries, defaults live in `PostmortemConfiguration`) claims due rows with `FOR UPDATE SKIP LOCKED`; a request counter vs. done counter gives one run in flight per incident and exactly one follow-up for triggers during a run; an expired lease is reclaimed. In tests call `PostmortemDrafting.regenerate(incidentId)` or `processDue()`. A run rebuilds the timeline section from timeline entries (`POSTMORTEM_*` entries excluded) and asks the `ChatModel` (purpose `postmortem.draft`) for the other sections; only sections whose source is still `AI` change (the timeline section too: a human edit to it sticks); on `LlmUnavailable` or invalid JSON the AI sections stay and `aiUnavailable=true`. Writes use a `revision` CAS and re-read after the model call, so a human edit during a run wins. **Concurrency:** `version` counts content changes; an edit is 409 `POSTMORTEM_VERSION_CONFLICT` only when its section changed after the caller's version (per-section check), so AI updates of other sections do not block people. Any content change (also by the AI) clears collected approvals. **Approval:** an *incident responder* is an active team member other than the owner who is the incident commander or the actor of any timeline entry of the incident. Order: responder, then owner (distinct). The owner alone finalizes when the owner is the commander (`COMMANDER_IS_OWNER`) or the team has no other member (`NO_OTHER_MEMBER`), recorded as `soleApproverReason` and in the timeline entry. The administrator approves only as a real member in the right role. Codes: 403 `NOT_AN_INCIDENT_RESPONDER`, `OWNER_APPROVAL_REQUIRED`; 409 `RESPONDER_APPROVAL_REQUIRED`, `DUPLICATE_APPROVER`, `POSTMORTEM_VERSION_CONFLICT` (approval must name the current version), `POSTMORTEM_ALREADY_APPROVED`, `POSTMORTEM_LOCKED` (edits after approval); 400 `UNKNOWN_POSTMORTEM_SECTION`, `INVALID_POSTMORTEM_EDIT` (≤ 20000 chars, ≤ 50 follow-ups of ≤ 500 chars, owners must be team members). Final approval writes `POSTMORTEM_APPROVED` (`details.postmortemId/version/approverIds/singleApproverReason`) and calls `KnowledgeIndexer.index(teamId, POSTMORTEM, postmortemId, "INC-n: title", markdown, incident serviceIds)` in one transaction. Partial approvals write no timeline entry (that would trigger a regeneration). Contracts unchanged; the postmortem module exposes no public API to other modules. |
| Wave D seed + happy path | `POST /api/v1/dev/seed` (package `devseed`, `@Profile("dev")`, admin-only, idempotent; 404 in every other profile), `compose.e2e.yaml` overlay (dev profile, postmortem debounce/poll PT1S, escalation poll PT5S), Playwright `happy-path.spec.ts` (report → bell → acknowledge → incident → copilot fallback step → Ran → timeline → postmortem timeline section → responder then owner approval), CI `e2e` job runs smoke + happy path with the overlay, docs. Fix: copilot searched playbooks and postmortems together, so after ~8 approved postmortems of similar incidents the playbooks dropped out of the top hits and the copilot answered `NO_MATCHING_PLAYBOOKS`. | Seed (via the modules' use cases only): team "Demo Payments", `olivia@helloalert.demo` (owner), `riley@` (responder, on call now), `sam@` (responder), `rita@` (reporter, not a member), all with password `demo` (reset on every seed); services `payments-api`/`checkout-worker`; settings Europe/Berlin, Monday 09:00, 5 min; rotation [Riley, Sam] starting at the latest handoff, plus a 7-day override for Riley whenever the rotation has moved on; two playbooks with `bash` commands and `<placeholders>`. Found again by email, team name, service name and playbook title. Run: `docker compose -f compose.yaml -f compose.e2e.yaml up -d --build --wait`, then `npm run e2e` in `frontend/`. The happy path uses unique titles, so it reruns against the same database (each run adds an approved postmortem to the demo team). **Contract change:** `KnowledgeRetriever.search(..., sourceType: SourceType? = null)` and `KnowledgeIndex.nearest/matching(..., sourceType)`; the copilot searches playbooks (8) and postmortems (3, model context only) separately. |

Current test counts: 509 backend tests and 123 frontend tests.

### Next, in order (at most 2 agents at a time; see "Working environment")

1. **Wave D:** the demo seed (`POST /api/v1/dev/seed`, dev profile: a demo team, users, services, a rotation, two sample playbooks, ideally an alert and an incident), the Playwright happy path of the First Vertical Slice (report an alert → on-call responder notified → acknowledge → create incident → copilot suggestion → record an outcome → postmortem draft → two-person approval; see the B2 row for running the stack and e2e, and the C1/C2 rows for behaviour without an LLM), and polish from the follow-ups below.

### Small follow-ups
- Servicecatalog UI: the admin team pickers only list teams the page already knows about. Switch them to `GET /api/v1/teams`, which now exists.
- Identity: team listing filters in memory, which is fine at MVP scale but should become a SQL filter later.
- Knowledge: chunks saved while embeddings were unavailable get vectors only on the next edit. Add a background re-embedding job.
- Frontend: the main bundle is over 500 kB since `react-markdown`. Lazy-load the playbook pages.
- On-call: the next 8 weeks show as a table; a calendar grid would be nicer.
- Incidents: commander reassignment has an API (`PUT /api/v1/incidents/{id}/commander`) but no UI.
- Alerts: if one escalation step throws, the poller's whole batch rolls back and retries, so one bad step can block the others. Handle steps one by one.
- Tests: `OpenAiModelsTest` (stub HTTP server with timeouts) failed once under very heavy machine load and passed on rerun. Watch for flakiness.
- Copilot: let users correct a recorded step outcome, and show which `unknowns` came from the model versus failed placeholder checks.
- Postmortem: follow-up owners can only be picked from current team members. The draft prompt was tested with a fake model only; try it against real OpenAI output.
- CI: the e2e job uses `docker compose up --wait --wait-timeout 300`, which was not verified locally (Compose v2.3.3 here). Check the first GitHub run.

### Working environment (lessons learned)
- The dev Mac has 4 CPUs and 8 GB RAM, so run **at most 2 agents at once**: one in the main checkout on `main`, one in a worktree. Five parallel agents once filled the disk and all failed.
- New worktrees are created from the remote's initial commit, so start with `git merge --ff-only main`. When finished, delete the worktree's `frontend/node_modules` and run `./gradlew clean`.
- Node 22 comes from nvm: `export PATH=$HOME/.nvm/versions/node/v22.23.5/bin:$PATH`. Agents may not source `nvm.sh`, and the system `node` is v16.
- The repo now lives in `~/Projects/helloAlert`, out of iCloud (in `~/Documents`, `fileproviderd` once offloaded tracked files such as `gradlew`; `git checkout -- <file>` restores them).
- `./gradlew --stop` stops every daemon on the machine, including another agent's build. Don't run it while another agent is building.
- Frontend tests use generous timeouts (5 s async, 30 s per test) because of machine load.

## Waves

| Wave | Work packages (run in parallel) | Depends on |
|------|----------------------------------|------------|
| 0 | Foundation: CI, auth, shared errors, TeamAccess, LLM ports, SPA shell | — |
| A | WP-A1 identity · WP-A2 servicecatalog · WP-A3 oncall · WP-A4 knowledge | Foundation |
| B | WP-B1 alerts + notifications + incidents + timeline · WP-B2 packaging + E2E harness | Wave A |
| C | WP-C1 copilot · WP-C2 postmortem | Wave B |
| D | Integration pass: E2E happy path of the First Vertical Slice, docs, polish | Wave C |

Every WP delivers **backend + frontend + OpenAPI + tests** for its module, and leaves `./gradlew ktlintCheck build` and the frontend checks (below) green.

## Rules for every work package

### Ownership (avoid merge conflicts)

- Backend code only under `src/main/kotlin/com/amina/helloAlert/<module>/` and `src/test/kotlin/com/amina/helloAlert/<module>/`.
- Frontend code only under `frontend/src/features/<module>/`. Register routes and nav in that folder's `index.ts`. Do not edit `frontend/src/app/*`, `frontend/src/components/layout/*`, or another feature's folder. If you need a shadcn component that is missing, add it with `npx shadcn@latest add <name>` (it lands in `frontend/src/components/ui/`, which is shared and append-only), then fix the import: shadcn sometimes writes `from "cn"`, which must be `from "@/lib/utils"`.
- OpenAPI: edit `docs/api/openapi.yaml` only **directly below your module's `# >>> paths: <module>` and `# >>> schemas: <module>` anchors**. Tag operations with your module name. Then run `npm run gen:api` in `frontend/` and commit `src/api/schema.d.ts`.
- Flyway migrations: use only your module's version range. Name files `V<n>__<module>_<what>.sql`. `spring.flyway.out-of-order` is on, so ranges may land in any order.

| Module | Migration versions | Backend package | Frontend folder |
|---|---|---|---|
| identity | V100–V199 | `identity`, `teams` | `features/identity` |
| servicecatalog | V200–V299 | `servicecatalog` | `features/servicecatalog` |
| oncall | V300–V399 | `oncall` | `features/oncall` |
| knowledge | V400–V499 | `knowledge`, `integrations/openai` | `features/knowledge` |
| alerts (+notifications) | V500–V599 | `alerts`, `notifications` | `features/alerts` |
| incidents (+timeline) | V600–V699 | `incidents` | `features/incidents` |
| copilot | V700–V799 | `copilot` | `features/copilot` |
| postmortem | V800–V899 | `postmortem` | `features/postmortem` |

- A module may add foreign keys only to `users`, `teams`, and tables of modules in **earlier waves**. A module never reads or writes another module's tables in code; it calls that module's public application API (the interfaces below).

### Backend conventions

- Hexagonal: `<module>/domain` (pure Kotlin), `<module>/application` (use cases + ports + the module's **public API interfaces**), `<module>/infrastructure` (jOOQ adapters, Spring config), `<module>/api` (REST controllers + DTOs).
- Use cases take an `Actor` (from `CurrentActor` in the controller) and authorize with `TeamAuthorization` (`requireMember`/`requireOwner`/`requireAdmin`); the administrator passes every team check.
- Throw subclasses of `shared.api.ValidationFailed`/`Forbidden`/`NotFound`/`Conflict`/`DependencyUnavailable` with a stable `code` (e.g. `ALERT_NOT_FOUND`, `ILLEGAL_ALERT_TRANSITION`). `GlobalExceptionHandler` maps them; do not write per-controller handlers.
- Inject `java.time.Clock`; never call `Instant.now()` in domain/application code.
- jOOQ via `DSLContext` with plain SQL (no code generation). Soft delete with `deleted_at`, filtered in every ordinary read.
- Every port with a jOOQ adapter also has an in-memory adapter and a shared `*Contract` test suite run against both (see `identity/application/TeamAccessContract`).
- Integration tests: annotate with `@IntegrationTest`, autowire `TestFixtures` (seed users/teams/members), and use `TestHttp(port)` with `Credentials`. Tests share one database, so use unique names and emails.
- Cross-module reactions use Spring `ApplicationEventPublisher` with event classes in the publisher's `application.events` package. Listeners use `@TransactionalEventListener(phase = AFTER_COMMIT)`, or `@EventListener` when they must run in the same transaction.
- Never log incident, alert, playbook, or postmortem free text. Log ids only.
- Background jobs: `@Scheduled` methods in `infrastructure`, polling due rows with `SELECT … FOR UPDATE SKIP LOCKED` so they are safe with several app instances. `@EnableScheduling` is added by WP-B1.

### Frontend conventions

- Data: TanStack Query + `api`/`unwrap` from `@/api/client` (typed from the generated schema). Query keys start with the module name: `['alerts', 'list', filters]`.
- UI: shadcn/ui components from `@/components/ui/*`, page frame `PageHeader` from `@/components/layout/PageHeader`, toasts via `sonner` (`toast.success`). Use the severity colors `text-sev-critical`, `bg-sev-high/15` and so on.
- Current user: `useMe()` (`isAdmin`, `teams[]` with `role`). Hide controls the user cannot use, but the backend is the authority.
- Tests: Vitest + Testing Library, using `mockApi` and `renderWithProviders`/`renderApp` from `@/test/*`. Cover each page's main flow and its error state.
- Checks (all must pass): `npm run lint && npm run format:check && npm run typecheck && npm test && npm run build`, plus `npm run gen:api` with no resulting diff.

### Definition of done for a WP

1. TDD: each behaviour starts as a failing test, both backend and frontend.
2. `./gradlew ktlintCheck build` is green (run `./gradlew ktlintFormat` first).
3. Frontend checks are green.
4. The OpenAPI contract is updated and the client regenerated.
5. Merged onto `main` as one or a few focused commits, then pushed to `origin/main`. There are no pull requests.

## Permission matrix (MVP)

| Capability | Admin | Team owner | Team responder | Other authenticated user |
|---|---|---|---|---|
| Create users, reset passwords, create teams | ✓ | | | |
| Manage team membership | ✓ | own team | | |
| Manage services of a team | ✓ | own team | | |
| Reassign a service to another team | ✓ | | | |
| Manage rotation, overrides, team settings | ✓ | own team | | |
| Manage playbooks | ✓ | own team | | |
| Read playbooks, schedules, members | ✓ | own team | own team | |
| List all services (to report an alert) | ✓ | ✓ | ✓ | ✓ |
| Create an alert | ✓ | ✓ | ✓ | ✓ |
| Acknowledge/resolve alerts, manage incidents, use copilot | ✓ | own team | own team | |
| Edit postmortem draft | ✓ | own team | own team | |
| Approve postmortem | per two-person rule | owner step | responder step | |

## Public module APIs (contracts)

Kotlin signatures that consumers code against. The owning WP implements them, as both a jOOQ and an in-memory adapter, and exposes the jOOQ adapter as a Spring bean.

### identity (WP-A1) — already present: `TeamAccess`, `TeamAuthorization`, `Actor`, `CurrentActor`

WP-A1 adds:
```kotlin
// identity.application
interface UserDirectory {
    fun find(userId: UUID): UserSummary?          // active users only
    fun findAll(userIds: Collection<UUID>): List<UserSummary>
}
data class UserSummary(val id: UUID, val email: String, val fullName: String)
```

### servicecatalog (WP-A2)
```kotlin
// servicecatalog.application
interface ServiceDirectory {
    fun find(serviceId: UUID): ServiceInfo?       // active services only
    fun listForTeam(teamId: UUID): List<ServiceInfo>
}
data class ServiceInfo(val id: UUID, val name: String, val teamId: UUID, val teamName: String)
```

### oncall (WP-A3)
```kotlin
// oncall.application
interface OnCallDirectory {
    /** The primary responder on call for [teamId] at [at]: override first, then rotation. Null if none. */
    fun currentResponder(teamId: UUID, at: Instant): OnCallAssignment?
    fun settings(teamId: UUID): TeamOnCallSettings  // defaults if never configured
}
data class OnCallAssignment(val userId: UUID, val startsAt: Instant, val endsAt: Instant, val source: Source) {
    enum class Source { ROTATION, OVERRIDE }
}
data class TeamOnCallSettings(val timezone: ZoneId, val handoffDay: DayOfWeek, val handoffTime: LocalTime, val ackTimeout: Duration)
```
A responder who has left the team (no active membership) is skipped, so `currentResponder` may return null.

### knowledge (WP-A4)
```kotlin
// knowledge.application
interface KnowledgeRetriever {
    /** Team-scoped hybrid search (pgvector cosine + Postgres full text) over playbook sections and approved postmortems. */
    fun search(teamId: UUID, query: String, limit: Int = 8, serviceId: UUID? = null, sourceType: SourceType? = null): List<KnowledgeHit>
}
data class KnowledgeHit(
    val sourceType: SourceType,                  // PLAYBOOK | POSTMORTEM
    val sourceId: UUID,                          // playbook id or postmortem id
    val sourceTitle: String,
    val sectionId: String,                       // stable within the source, e.g. "s3"
    val sectionHeading: String,                  // e.g. "Restart the API"
    val excerpt: String,                         // markdown text of the section (bounded, ~2k chars)
    val score: Double,
)
enum class SourceType { PLAYBOOK, POSTMORTEM }

interface PlaybookCatalog {
    fun get(playbookId: UUID): PlaybookDocument?   // active only
    fun listForTeam(teamId: UUID, serviceId: UUID? = null): List<PlaybookDocument>
}
data class PlaybookDocument(val id: UUID, val teamId: UUID, val title: String, val serviceIds: Set<UUID>, val sections: List<PlaybookSection>, val updatedAt: Instant)
data class PlaybookSection(val id: String, val heading: String, val level: Int, val markdown: String, val commands: List<PlaybookCommand>)
data class PlaybookCommand(
    val id: String,                // "<sectionId>.c<n>", stable while the playbook is unchanged
    val language: String?,         // fence info string, e.g. "bash"
    val template: String,          // exact code block text
    val placeholders: List<String> // names found in the template: <name>, {{name}}, ${NAME}
)

interface KnowledgeIndexer {
    /** Upserts a non-playbook document (used by postmortem on approval). Idempotent by (sourceType, sourceId). */
    fun index(teamId: UUID, sourceType: SourceType, sourceId: UUID, title: String, markdown: String, serviceIds: Set<UUID>)
    fun remove(sourceType: SourceType, sourceId: UUID)
}
```
Markdown is parsed deterministically, with no LLM: split it into sections by headings and take the commands from fenced code blocks. Embeddings come from the configured `EmbeddingModel` (dimension 1536). Store them as `vector(1536)` with an HNSW index. Use `CREATE EXTENSION IF NOT EXISTS vector` in the first knowledge migration.

### alerts + notifications + incidents (WP-B1)
```kotlin
// incidents.application
interface IncidentReader {
    fun get(incidentId: UUID): IncidentView?
}
data class IncidentView(
    val id: UUID, val teamId: UUID, val number: Long, val title: String, val status: IncidentStatus,
    val severity: Int, val commanderId: UUID?, val serviceIds: Set<UUID>, val alerts: List<LinkedAlert>,
    val openedAt: Instant, val resolvedAt: Instant?, val closedAt: Instant?,
)
data class LinkedAlert(val id: UUID, val title: String, val description: String, val serviceId: UUID, val severity: Int, val createdAt: Instant)
enum class IncidentStatus { OPEN, INVESTIGATING, RESOLVED, CLOSED }

interface IncidentTimeline {
    fun append(incidentId: UUID, entry: NewTimelineEntry): TimelineEntry
    fun list(incidentId: UUID): List<TimelineEntry>   // ordered by occurredAt, then sequence
}
data class NewTimelineEntry(
    val type: String,            // e.g. STATUS_CHANGED, NOTE, ALERT_LINKED, SEVERITY_CHANGED, COPILOT_STEP_RAN, POSTMORTEM_APPROVED
    val actorId: UUID?,          // null = system
    val summary: String,         // one human-readable line
    val details: Map<String, Any?> = emptyMap(), // JSON-serializable
    val occurredAt: Instant,
)
data class TimelineEntry(val id: UUID, val incidentId: UUID, val sequence: Long, val type: String, val actorId: UUID?, val summary: String, val details: Map<String, Any?>, val occurredAt: Instant)

// incidents.application.events — published after commit
data class IncidentTimelineChanged(val incidentId: UUID, val teamId: UUID, val entryId: UUID)
data class IncidentStatusChanged(val incidentId: UUID, val teamId: UUID, val from: IncidentStatus, val to: IncidentStatus)
```
The incident commander defaults to the responder who created the incident. Alert and incident severity use 1 = Critical, 2 = High, 3 = Moderate, and an incident's severity is the most severe of its linked alerts unless changed with a reason.

## Work packages

### WP-A1 identity — users, teams, membership (BE + FE)
- Admin creates users (`POST /api/v1/users`: email, fullName, initialPassword), lists them (search, paging), resets passwords, and deactivates users (soft delete; deactivated users fail authentication).
- Admin lists all teams; members list their own teams. Team detail returns its members.
- Admin creates teams through the existing `POST /api/v1/teams`. Extend it to accept `ownerUserId` (an existing user) as an alternative to creating the owner inline.
- The owner (or admin) adds an existing user by email as RESPONDER and removes members. Admin transfers ownership atomically: the old owner becomes RESPONDER. The sole owner cannot be removed.
- Implement `UserDirectory`.
- FE: Teams list → team detail (members tab with add/remove for owners), plus an admin "Users" page (nav visible only to admins). Other modules add their own team-scoped pages under `/teams/:teamId/...`.

### WP-A2 servicecatalog (BE + FE)
- A service has a name (unique case-insensitively among active services), a description, an owning team, and an optional runbook link. Owners create, edit and archive their team's services.
- Only the admin reassigns a service to another team. Existing alerts and incidents keep the team they were routed to. Future alerts route to the new team.
- `GET /api/v1/services` lists all active services, with team name, for every authenticated user (the reporter's picker). Implement `ServiceDirectory`.
- FE: a Services page (all services, filter by team, create/edit for owners) and a service picker component exported from `features/servicecatalog` (`<ServicePicker value onChange />`), which WP-B1 uses in the alert form.

### WP-A3 oncall — rotation + overrides (BE + FE)
- Team settings: timezone (IANA), handoff day and time, and acknowledgement timeout (1–60 min, default 10).
- Rotation: an ordered list of team members and a start week. The responder changes at every handoff, keeps cycling, and skips non-members. Owners edit the order, and changes take effect from the current shift onwards.
- Overrides: a user, a start and an end. They win over the rotation, the latest-created one wins when overrides overlap, and owners create and delete them.
- `GET /api/v1/teams/{teamId}/oncall/shifts?from&to` returns the computed shifts for the calendar. `GET /api/v1/teams/{teamId}/oncall/current` returns the current shift. Implement `OnCallDirectory`, with heavy unit tests on timezone and DST behaviour around handoff.
- FE: an On-call page: pick a team (from `me.teams`), see who is on call now plus a calendar or list of the next 8 weeks, and an editor for rotation order, settings and overrides (owners).

### WP-A4 knowledge — playbooks + retrieval + OpenAI adapter (BE + FE)
- Playbooks: title, Markdown body (paste, or upload a `.md` file of at most 1 MB), and service tags (services of the same team). Owners create, edit (overwriting) and archive them. Members read them. Parse them into sections and commands on save.
- Indexing: section chunks are stored with embeddings and a `tsvector`, and re-indexed on edit. `KnowledgeRetriever` does hybrid ranking (vector + full text, reciprocal rank fusion), boosted when the service matches. Implement `PlaybookCatalog`, `KnowledgeRetriever` and `KnowledgeIndexer`.
- `POST /api/v1/teams/{teamId}/knowledge/search` (members) is used for debugging and the UI.
- `integrations/openai`: `OpenAiChatModel` (Responses or Chat Completions API with JSON-schema structured outputs, timeout, bounded retry, mapping errors to `LlmUnavailable`) and `OpenAiEmbeddingModel` (`text-embedding-3-small`, batching). Use Spring `RestClient`, not an SDK. Config: `helloalert.llm.provider=openai`, `helloalert.llm.openai.api-key` (env `OPENAI_API_KEY`), `helloalert.llm.openai.chat-model` (default `gpt-5-mini`), `helloalert.llm.openai.embedding-model`, `helloalert.llm.openai.base-url`. Add an admin opt-in guard: startup fails unless `helloalert.llm.external-data-sharing-acknowledged=true` when the provider is external. Test against a local stub HTTP server (`com.sun.net.httpserver` or MockWebServer), never the real API.
- FE: a Playbooks page (team picker, list, filter by service), a playbook viewer (rendered Markdown with highlighted command blocks; use `react-markdown` + `remark-gfm`), and an editor (textarea with preview, `.md` upload, service tags).

### WP-B1 alerts + notifications + incidents + timeline (BE + FE)
- Alerts: anyone authenticated creates one (title, description, serviceId, severity 1–3). The team comes from `ServiceDirectory`, and the reporter and timestamps are recorded. States are `CREATED → ACKNOWLEDGED → RESOLVED → CLOSED`, and illegal transitions return 409 `ILLEGAL_ALERT_TRANSITION`. Severity changes need a reason and write an audit record. Lists support filters (team, status, severity, mine).
- Routing and escalation: on create, notify `OnCallDirectory.currentResponder`. If nobody acknowledges within the team's `ackTimeout`, notify the same responder again; if still unacknowledged after another timeout, notify the team owner. If there is no responder, notify every member including the owner, and set `routingState = NEEDS_ATTENTION`. Pending steps are stored in a DB-backed escalation queue processed by a `@Scheduled` poller with `SKIP LOCKED`, so they survive restarts. Acknowledging cancels pending steps.
- Notifications: an in-app inbox per user (`GET /api/v1/notifications?unreadOnly`, `POST …/{id}/read`, `POST …/read-all`, unread count). The FE polls every 10 s.
- Incidents: a member creates one from one or more alerts of the same team, or links and unlinks alerts. States are `OPEN → INVESTIGATING → RESOLVED → CLOSED` (and `RESOLVED → INVESTIGATING` to reopen). Closing an incident closes its linked alerts and records each transition. Incidents carry a team-scoped number (`INC-42`), a commander, and responder notes (`POST …/notes`) that go on the timeline. Implement `IncidentReader` and `IncidentTimeline`, and publish the events above.
- FE: the Alerts page (filters, a "Report alert" dialog using `<ServicePicker>`, ack/resolve actions), alert detail (routing and notification history, severity change, "Create incident"/"Link to incident"), the `NotificationBell` (unread badge, dropdown, mark read), the Incidents list, and incident detail (status controls, linked alerts, timeline with a note composer). Incident detail renders `<CopilotPanel incidentId teamId />` from `@/features/copilot` and `<IncidentPostmortemPanel incidentId teamId />` from `@/features/postmortem` as tabs or a side panel.

### WP-B2 packaging + E2E harness
- A multi-stage `Dockerfile` for the API (Gradle build → JRE 21), a `frontend/Dockerfile` (build → nginx serving the SPA and proxying `/api` to the API), and `compose.yaml` services `api` and `web` next to `postgres`, with health checks (`/actuator/health/readiness`).
- A Playwright project in `frontend/e2e/`, with `npm run e2e` against a running stack (`docker compose up`) and a smoke test (sign in as admin, see the shell). Add a separate CI job that builds the images and runs the E2E smoke test.
- A seed script or admin-only endpoint `POST /api/v1/dev/seed`, enabled only with the `dev` profile, that creates a demo team, users, services, a rotation and two sample playbooks.
- Update `docs/LOCAL_DEVELOPMENT.md` and add a root `README.md`.

### WP-C1 copilot (BE + FE)
- `POST /api/v1/incidents/{id}/copilot/suggestions` (members) builds a query from the incident and its linked alerts, calls `KnowledgeRetriever.search` (playbooks and postmortems), and asks the `ChatModel` (with structured output) to choose up to 5 next steps. Each step has `playbookId`, `sectionId`, `commandId?`, `placeholderValues`, `rationale`, `confidence` (LOW/MEDIUM/HIGH), `expectedOutcome`, and `unknowns` (placeholders it could not fill).
- **Server-side guard:** each `commandId` must exist in `PlaybookCatalog`. The rendered command is the template with only the placeholders substituted. Values must match `^[A-Za-z0-9._:/@=,+-]{1,200}$` and must not start with `-`, and a value that fails the check stays as a visible placeholder. Steps that cite unknown sources are dropped. Model text is never used as a command.
- With no LLM (`LlmUnavailable`), fall back to the top retrieved sections and their commands with unfilled placeholders, at `confidence=LOW`, and say so in the response.
- Suggestions are persisted (a suggestion set and its steps). Members record the outcome of each step: `RAN`, `FAILED` (optional output, at most 20 KB, stored but never logged), or `SKIPPED`, plus a note. Each outcome appends a timeline entry (`COPILOT_STEP_RAN`/`…_FAILED`/`…_SKIPPED`) with the command and playbook reference. Suggestions can be regenerated, and prior outcomes are passed back to the model as context.
- FE: implement `CopilotPanel`. It shows a "Suggest next steps" button and step cards with the rendered command, a Copy button, unfilled placeholders highlighted, rationale, confidence, a source link to the playbook section, and Ran/Failed/Skip actions with a dialog for pasting output. Show history.

### WP-C2 postmortem (BE + FE)
- Each incident has one postmortem draft, created on the first `IncidentTimelineChanged`. Its sections are summary, customerImpact, detection, timeline, response, rootCause, resolution and followUps (a list of items with an optional owner). Each section stores its content, `source` (`AI` or `HUMAN`) and `updatedAt`.
- Auto-update: on `IncidentTimelineChanged` or `IncidentStatusChanged`, regenerate the draft asynchronously, debounced (one run in flight per incident). Use the `ChatModel` with structured output over the incident, alerts, timeline and copilot outcomes. Only sections whose `source` is still `AI` are overwritten. The timeline section is always also rebuilt deterministically from timeline entries, so a useful draft exists without an LLM.
- Editing: members update sections (which sets `source=HUMAN`) with optimistic concurrency (a `version` field; a stale write returns 409).
- Approval follows the two-person rule in ARCHITECTURE_AND_STANDARDS: `POST …/approvals` with `{ version }`. An approval is bound to the draft version, and any edit clears collected approvals. Once fully approved, the status is `APPROVED`, the draft is locked, a `POSTMORTEM_APPROVED` timeline entry is written, and the postmortem is indexed through `KnowledgeIndexer` (`SourceType.POSTMORTEM`). The draft can be exported as Markdown (`GET …/postmortem.md`).
- FE: implement `IncidentPostmortemPanel` (live draft with per-section editing, AI/human badges, the approval panel showing who approved and who is still needed, and a conflict banner on 409) and the Postmortems page (list across the user's teams with status filters).
