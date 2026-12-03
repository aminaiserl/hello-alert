# MVP Backlog

Progress, the next steps, and how to resume are tracked in `BUILD_PLAN.md` ("Progress and how to resume").

Priorities: **P0** blocks the working vertical slice; **P1** is needed for a safe pilot; **P2** is an improvement after the first pilot. Estimates are intentionally omitted until integrations and acceptance criteria are clear. Product decisions agreed so far are recorded below; unchecked Epic 0 items remain open.

## Epic 0 — Requirements and Foundations

### Confirmed decisions

- MVP users are on-call engineers and reporters operating critical software. The first alert source is manual; SLO/Grafana-generated alerts are future scope.
- Users have local accounts and may belong to multiple teams. Roles are team owner and responder. SSO is a future extension.
- The first instance administrator is created through a one-time setup flow. The administrator creates users, resets their passwords, and assigns team owners; team owners manage team membership. Local accounts use email and password; there is no public self-registration in the MVP.
- A team has members, owners, responders, services, weekly on-call schedules, playbooks, and post-mortems. A service has exactly one owning team; the reporter selects a service instead of a team.
- A manual alert requires a title, description, service, and reporter-selected severity: 1 Critical (broad/critical customer impact or core service unavailable), 2 High (major feature degraded for multiple users), 3 Moderate (limited impact or workaround available). Severity changes require a reason and audit record.
- Alerts and incidents are separate. An alert may begin without an incident; a responder creates or links an incident. One incident may have multiple linked alerts.
- Initial alert states are `Created → Acknowledged → Resolved → Closed`. Initial incident states are `Open → Investigating → Resolved → Closed`. Closing an incident automatically closes its linked alerts. Alert lifecycle configuration is a later iteration.
- Each team has a timezone-aware weekly schedule with one primary responder for the active shift. The team owner chooses the weekly handoff day/time and configures the acknowledgement timeout (10-minute default; 1–60 minute range). Notifications are in-app. After the timeout, retry once and then notify the team owner. If there is no active schedule or eligible responder, notify every team member, including the owner.
- Team owners create, edit, and archive team-owned playbooks in the application as Markdown records with a title and optional service tags.
- Team knowledge is team-scoped. Playbooks and post-mortems are owned by a team; each post-mortem is linked to an incident. The incident has its own timeline. An editable post-mortem draft is updated as the incident unfolds and requires human approval before finalization.
- A general LLM SPI allows provider implementations to be added or replaced. The instance administrator configures one provider/model per instance. Choosing an external provider requires explicit admin opt-in to sending configured incident/knowledge data; raw incident text is excluded from application logs by default.
- Operational records are kept until explicitly deleted by default; the instance administrator can configure retention.
- The incident-linked post-mortem draft includes summary, customer impact, detection, timeline, response/actions, root cause, resolution, and follow-up items. It updates from incident timeline events and responder-entered notes and requires human approval before finalization.
- The initial deployment target is a self-hosted, single-tenant application packaged with Docker Compose.
- Assistant-proposed consequential actions require human approval before execution.
- (2026-12-03) A React SPA (`frontend/`) is in scope. Alerts stay manual-only. Platform features get depth first; see `BUILD_PLAN.md` for the work packages.
- (2026-12-03) Playbooks are Markdown (paste or `.md` upload) with a single current version; no PDF and no version history.
- (2026-12-03) The runbook copilot suggests playbook-derived commands with filled placeholders and sources; engineers copy/run them and record outcomes. The system never executes commands.
- (2026-12-03) OpenAI is the first LLM provider behind the SPI; embeddings in pgvector.
- (2026-12-03) On-call: ordered weekly rotation with automatic handoff plus overrides.
- (2026-12-03) Post-mortem: two-person approval (incident responder, then owner), single-approver fallback when the commander is the owner or the team has one member.
- (2026-12-03) MVP auth is HTTP Basic against database users; notifications are polled by the SPA.

### Remaining decisions

- [ ] **P1** Confirm whether the 10-minute default and 1–60 minute configurable range for acknowledgement timeout fit pilot teams.
- [ ] **P0** Define local password/session policy (MVP: Basic auth, see BUILD_PLAN) and detailed owner/responder permission boundaries (MVP matrix in BUILD_PLAN).
- [ ] **P1** Define deletion/redaction and backup/restore behavior for operational and audit records, including handling of incident data sent to an external LLM.
- [x] **P1** Define post-mortem editing and archival details; playbook creation/edit/archive uses Markdown records with a title and optional service tags.
- [x] **P1** Define details of the post-mortem edit and approval workflow, including whether approval requires a particular responder/owner role.
- [x] **P1** Select concrete LLM provider implementations and define their configuration requirements behind the general SPI (OpenAI; `helloalert.llm.*`).
- [x] **P1** Define service catalog fields and behavior when service ownership changes (see BUILD_PLAN WP-A2).
- [ ] **P1** Define availability and operational requirements beyond the initial Docker Compose target.

## Epic 1 — Application Foundation and API

- [x] **P0** Implement the documented hexagonal architecture and module boundaries.
- [x] **P0** Establish the test foundation for red-green-refactor TDD and shared ContractTest suites.
- [x] **P0** Define how in-memory and production implementations are provided behind the same port for ContractTest runs.
- [x] **P0** Implement local account authentication, team membership, and owner/responder authorization.
- [x] **P0** Define REST API contracts, validation, stable error responses, and correlation IDs.
- [ ] **P0** Add health/readiness endpoints and an initial Docker Compose deployment.
- [x] **P1** Add an OpenAPI specification and API compatibility rules.
- [ ] **P1** Keep the authentication boundary replaceable so an SSO adapter can be added later.

## Epic 2 — Teams, Services, Schedules, and Alerts

- [x] **P0** Implement teams, memberships, owner/responder roles, and team-scoped authorization.
- [x] **P0** Implement team-owned services with exactly one owning team (`ServiceDirectory`); resolving an alert's team is part of WP-B1.
- [ ] **P0** Implement weekly schedules with a team timezone and one primary responder per shift.
- [ ] **P0** Implement manual alert creation requiring title, description, service, and severity (1–3); record reporter and timestamps.
- [ ] **P0** Implement alert states and allowed transitions: Created, Acknowledged, Resolved, Closed.
- [ ] **P0** Notify the active primary responder in-app; after the configured timeout, retry once and notify the team owner.
- [ ] **P0** Notify every team member, including the owner, when no active schedule or eligible responder is available; mark the alert's routing state for attention.
- [ ] **P0** Support severity changes with a required reason and audit record.
- [ ] **P1** Add configurable alert lifecycle stages after the fixed MVP lifecycle is proven.

## Epic 3 — Incidents and Timeline

- [ ] **P0** Let responders create incidents and link/unlink eligible alerts.
- [ ] **P0** Support multiple alerts linked to one incident while keeping alert and incident as separate records.
- [ ] **P0** Implement incident states and explicit transitions: Open, Investigating, Resolved, Closed.
- [ ] **P0** Record an incident timeline of status changes and relevant actions with actor and timestamp.
- [ ] **P0** Close all linked alerts automatically when an incident is closed and record the resulting transitions.
- [ ] **P1** Add incident activity and alert/incident history views through the API.

## Epic 4 — AI Assessment and Recommendations

- [ ] **P0** Define the assessment schema for summary, symptoms, affected service, impact, time information, unknowns, confidence, and evidence. Preserve reporter-selected severity as the authoritative initial value.
- [ ] **P0** Write behavior tests before production implementation; use Nullables/fixtures and minimal mocks.
- [ ] **P0** Define the `IncidentAnalyzer` port and implement a deterministic test adapter.
- [ ] **P0** Implement the configured LLM adapter with constrained structured output, validation, timeouts, and failure handling.
- [ ] **P0** Return supporting evidence and explicit unknowns; do not present model output as verified fact.
- [ ] **P0** Generate escalation recommendations from service ownership and the active on-call schedule; expose reasons and uncertainty.
- [ ] **P1** Build a reviewed example set and measure extraction, recommendation, and abstention behavior.
- [ ] **P1** Decide whether the assistant may suggest severity in addition to the required reporter-selected severity.

## Epic 5 — Team Knowledge, RAG, and Post-Mortems

- [ ] **P0** Implement owner-managed, team-scoped playbook and post-mortem records.
- [ ] **P0** Define the knowledge document model: content, team, source, timestamps, version, and access scope.
- [ ] **P0** Define the `IncidentRetriever` port and implement retrieval over controlled fixtures for the vertical prototype.
- [ ] **P1** Select and connect persistence/vector search after checking self-hosting constraints.
- [ ] **P1** Implement normalization, chunking, embeddings, updates/deletion, and source provenance.
- [ ] **P1** Return top-k team-scoped results with relevant excerpts and source references.
- [ ] **P1** Evaluate retrieval on a query set and record relevance and failure cases.
- [ ] **P1** Add shared ContractTest suites for in-memory and production persistence/retrieval implementations.
- [ ] **P1** Generate and continuously update an editable draft post-mortem from incident timeline and responder input.
- [ ] **P1** Require authorized human review and approval before finalizing a post-mortem.

## Epic 5b — Runbook Copilot

- [ ] **P0** Extract steps and commands (fenced code blocks, placeholders) from Markdown playbooks deterministically.
- [ ] **P0** Suggest next steps for an incident with filled placeholders, rationale, confidence, and playbook section references; reject commands not present in a playbook.
- [ ] **P0** Record step outcomes (ran/failed with output/skipped) on the incident timeline.
- [ ] **P1** Degrade to retrieval-only suggestions when no LLM provider is configured.

## Epic 7 — Web UI

- [ ] **P0** React SPA shell, sign-in, navigation, and per-feature pages for every module.
- [ ] **P1** Playwright happy-path E2E of the first vertical slice.

## Epic 6 — Consequential Actions, Security, and Pilot

- [ ] **P0** Store assistant-proposed actions separately from execution results.
- [ ] **P0** Implement approval/rejection of a specific unchanged action, with authorization checks and audit records.
- [ ] **P0** Block execution without valid approval and prevent duplicate execution.
- [ ] **P0** Keep secrets and sensitive data out of logs; implement the agreed data-retention policy.
- [ ] **P1** Add latency and failure metrics for LLM, retrieval, and notification processing.
- [ ] **P1** Prepare end-to-end scenarios: low confidence, no similar cases, unknown service, no active on-call responder, LLM failure, repeated approval, and incident closure with linked alerts.
- [ ] **P1** Have a human review results on the test set and agree on quality thresholds before the pilot.
- [ ] **P2** Prepare operating, configuration, backup, restore, and dependency-failure instructions.

## First Vertical Slice

Implement one end-to-end path: local user and team setup → team service and weekly on-call schedule → reporter creates an alert using the service and severity → in-app notification and acknowledgement → responder creates an incident and links the alert → team-scoped playbook retrieval and AI-supported investigation → continuously updated post-mortem draft → human review and approval → incident closure closes its linked alert. Use in-memory adapters where practical, then run the shared ContractTest suites against production adapters as they are introduced.

## MVP Acceptance Criteria

- An authenticated reporter can create an alert by selecting a service without knowing its owning team.
- The alert is routed to the active primary on-call responder, with the agreed retry and team-owner notification behavior.
- A responder can acknowledge the alert, create an incident, and link multiple alerts to that incident.
- The assistant retrieves only the team's permitted playbooks and post-mortems and shows supporting sources or clearly reports that no suitable evidence was found.
- The post-mortem draft updates from incident activity, can be edited, and cannot become final without human approval.
- Closing an incident closes all linked alerts and records those transitions.
- No assistant-proposed consequential action executes without explicit approval from an authorized user.
- Quality and adapter contracts are evaluated against agreed examples; failures and uncertainty are visible and auditable.
