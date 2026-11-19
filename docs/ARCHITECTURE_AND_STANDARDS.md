# Architecture and Development Standards

Status: working proposal for the MVP. This document records initial decisions and assumptions; integration and operational details will be refined as requirements become clearer.

## Product Goal

The product is a self-hosted, AI-powered alert and incident management assistant for on-call engineers. A reporter creates an alert by providing a title, description, service, and severity. The service identifies its single owning team, whose active on-call responder receives an in-app notification. Responders acknowledge alerts and may create an incident or link the alert to an existing incident. The assistant uses team-owned playbooks and past post-mortems to support investigation and maintain a draft post-mortem as the incident unfolds. A human reviews and approves the post-mortem before it is finalized. Assistant-proposed consequential actions require explicit human approval; routine system behavior such as notifying the scheduled responder follows configured rules.

## MVP Scope

The first version will:

- Support local user accounts, multiple teams per user, and team owner/responder roles.
- Create the first instance administrator through a one-time setup flow. The instance administrator creates users, resets their passwords, and assigns team owners; team owners manage membership in their teams. Local authentication uses email and password; there is no public self-registration in the MVP.
- Let team owners manage their team, services, weekly on-call schedules, playbooks, and post-mortems.
- Let reporters create alerts with a title, description, service, and reporter-selected severity: 1 Critical (broad/critical customer impact or core service unavailable), 2 High (major feature degraded for multiple users), or 3 Moderate (limited impact or a workaround is available). Severity may be changed later with a reason and audit record. Each service has exactly one owning team; the reporter does not need to know or select the team.
- Notify the active primary on-call responder in-app. Team owners configure the team's weekly handoff day/time in its timezone and acknowledgement timeout (10 minutes by default; configurable from 1 to 60 minutes). If the responder does not acknowledge within that timeout, retry once and then notify the team owner. If there is no active schedule or eligible on-call responder, notify every team member, including the owner. The initial notification channel is in-app; no external paging integration is included.
- Keep alerts and incidents as separate records. An alert can exist without an incident; responders can link multiple alerts to one incident. Incidents have their own timeline and explicit state transitions.
- Start with alert states `Created → Acknowledged → Resolved → Closed` and incident states `Open → Investigating → Resolved → Closed`. Closing an incident automatically closes its linked alerts. Teams may configure the alert lifecycle in a later iteration.
- Let team owners create, edit, and archive team-owned playbooks in the application as Markdown records, with a title and optional service tags. Retrieve relevant knowledge only from the current team's playbooks and post-mortems, and provide source references with recommendations.
- Continuously update an editable incident-linked post-mortem draft with summary, customer impact, detection, timeline, response/actions, root cause, resolution, and follow-up items. Use incident timeline events and responder-entered notes as input. A human must approve it before it becomes final.
- Define a general LLM SPI that allows provider implementations to be replaced or added. The instance administrator configures one provider/model per instance, with local and external model options.
- Require explicit instance-administrator opt-in when configuring an external LLM provider, acknowledging that configured incident and knowledge data may be sent to that provider. Exclude raw incident text from application logs by default and make data retention configurable.
- Keep operational records until explicitly deleted by default; allow the instance administrator to configure retention.
- Be self-hostable as a single-tenant application, initially packaged for Docker Compose.

Unless requirements change, the MVP excludes autonomous action execution, complex multi-agent workflows, training a custom model, real-time telemetry processing, a full UI, and integrations with multiple incident-management systems.

## Architectural Direction

Start with a Kotlin and Spring Boot modular monolith built using hexagonal architecture (ports and adapters). This keeps development and operation simple while establishing boundaries that can be split into services later if needed.

Suggested modules or bounded contexts:

- `alert`: manual alert intake, alert lifecycle, routing, and responder acknowledgement.
- `incident`: incident lifecycle, alert associations, timeline, and status history.
- `assessment`: incident information extraction, evidence, rationale, and confidence.
- `knowledge`: team-owned playbooks and post-mortems, ingestion, embeddings, and retrieval.
- `postmortem`: incident-linked draft generation, editing, review, approval, and finalization.
- `servicecatalog`: team-owned services and their single owning team.
- `oncall`: schedules, shifts, and escalation rules.
- `approval`: proposed actions, approval or rejection, and decision audit.
- `identity`: local users, team membership, and owner/responder authorization.
- `integrations`: adapters for LLMs, persistence, and external systems.

Within each module, dependencies point inward: the domain does not depend on Spring, an LLM SDK, a database, or HTTP. The application layer defines use cases and the ports they need. Infrastructure implements those ports with adapters. REST controllers and other driving adapters translate external requests into application commands. Persistence, LLM, retrieval, and external-system integrations are driven adapters. Domain rules must not depend on specific adapters.

```text
HTTP client
  -> REST controller / request validation
  -> application use case
  -> domain rules
  -> ports (repository, LLM, retrieval, service catalog, on-call, action executor)
  -> infrastructure adapters
```

Modules communicate through another module's public application API, not its internal classes or tables. Do not introduce distributed services or queues until specific scale or reliability requirements call for them.

## Main Flows

1. `POST /api/v1/alerts` validates the required title, description, service, and reporter-selected severity. `ServiceCatalog` resolves the service's owning team.
2. `OnCallDirectory` resolves the active primary from the team's weekly schedule. The system creates an in-app notification. If it remains unacknowledged for the configured timeout, the system retries once and then notifies the team owner.
3. The assistant assesses the alert, retrieves similar team-scoped playbooks and post-mortems, and returns supporting sources, uncertainty, and recommendations. Missing information is represented as unknown rather than invented.
4. A responder acknowledges the alert and may create an incident or link it to an existing incident. Multiple alerts may be associated with one incident. The incident maintains its own timeline and state transitions.
5. Incident activity updates the editable post-mortem draft. An authorized human reviews and approves the draft before finalization. Closing an incident closes its linked alerts.
6. Assistant-proposed consequential actions remain pending. Approval is a separate command (`POST /api/v1/actions/{id}/approval`) that checks the action state and records an audit event; an executor acts only after approval.

## AI and RAG Rules

- Treat the LLM as an untrusted external dependency: validate structured output against a schema, set size and timeout limits, and handle refusals or invalid JSON.
- Treat reporter-selected severity as authoritative in the MVP. AI severity suggestions remain out of scope until their role and criteria are explicitly agreed.
- Separate facts extracted from the request, facts found in the knowledge base, and model assumptions; return source references and relevant excerpts.
- If evidence is insufficient, say so and indicate low confidence. Do not present a similar incident as proven identical.
- Restrict retrieval to data the user is allowed to access; store source and version metadata. Do not send secrets or personal data to a model without an approved policy.
- Treat prompt injection in incident text and documents as possible: source content is data, not instructions to tools.
- Expose model tools through an allowlist of narrow operations. Do not give the model direct access to arbitrary SQL, shell commands, or network requests.
- Make severity assessments and escalations auditable: return the reasons, input fields, and applicable rule where possible.

## Security and Reliability

- Action execution is deny-by-default: no approval means no execution. Approval is bound to a specific action and version of its parameters.
- Enforce team-scoped permissions for reading and managing knowledge, schedules, alerts, incidents, and post-mortems. Owners manage team membership, schedules, services, and team knowledge; responders handle alerts/incidents and review incident drafts. Hiding a UI button is not sufficient authorization.
- Make action creation and execution idempotent; prevent duplicate approvals and repeated execution.
- Do not log secrets, tokens, or full user descriptions by default. Redact sensitive fields and define retention periods.
- Make external-adapter failures explicit and observable; apply timeouts and bounded retries at integration boundaries.
- Audit recommendation creation, approval or rejection, and action results, including actor and timestamp.

## TDD and Testing Standards

- Develop all production code using TDD: first write a test and confirm that it fails for the expected reason; then write the smallest implementation that makes it pass; refactor if needed and run the tests again (red → green → refactor).
- Do not add implementation before its corresponding failing test. Tests should describe observable behavior rather than duplicate implementation details.
- Use Nullables for test data according to the project's agreed approach; keep mocks to a minimum. Prefer simple real objects, test builders or fixtures, and in-memory implementations when they make tests clearer and faster.
- For every port with both an in-memory and a production implementation, maintain a shared ContractTest suite. Run the same behavioral tests against both implementations and require both to pass. Concrete test classes provide the implementation and setup; contract scenarios and assertions remain shared.
- Contract tests verify port semantics and invariants (for example, save/read behavior, sorting, filtering, or idempotency), not database- or adapter-specific details.
- Use unit tests for domain rules and use cases, and integration tests for real adapter and HTTP boundaries. Use fixed responses or fixtures for LLM tests; do not rely on a live LLM for deterministic tests.
- Tests must be repeatable and independent of execution order and external state. Start external dependencies only when testing the corresponding adapter or contract.

## Code Standards

- Use Kotlin/JVM 21 and Spring Boot. Use the versions already configured in the project; make dependency upgrades as deliberate, separate changes.
- Follow Kotlin conventions: prefer immutable `val`, keep functions small, use explicit types at public boundaries, and use nullability rather than sentinel values.
- Use `PascalCase` for types and `camelCase` for functions and properties; avoid unclear abbreviations.
- Keep business rules out of controllers, ORM models, and prompt templates. Put them in the domain or application use cases and cover them with tests during implementation.
- Keep API DTOs separate from domain types and persistence models. Never return persistence entities directly to clients.
- Return stable API errors with a code, message, and correlation ID; do not expose internal stack traces or secrets.
- Read configuration and secrets from external settings or environment variables; never commit keys or production credentials.
- Add a library only for a concrete need; wrap external clients behind interfaces and adapters.
- Follow the TDD and testing standards above for every behavior change.
- Update API documentation or contracts when the API changes; use versioned migrations for database schema changes.
- Treat `docs/api/openapi.yaml` as the version-controlled contract for public REST endpoints. Review contract changes with implementation changes; keep the runtime-generated Springdoc description useful for local exploration.

## Observability and Quality

Every request should have a correlation ID and observable stages: analysis, retrieval, context lookup, recommendation generation, and approval or execution. MVP quality measures include structured-field extraction quality, top-k retrieval relevance, the share of recommendations with verifiable sources, and failure rates for external dependencies. If AI severity suggestions are added later, evaluate their accuracy separately against a labeled example set. Do not reduce model quality to one score without reviewing errors by category.

## Open Decisions

The following details remain to be agreed before the relevant implementation work: password/session policy for local accounts; deletion/redaction and backup policy; post-mortem editing and approval permissions; detailed authorization boundaries for team owners and responders; service catalog fields and ownership-change behavior; concrete LLM provider implementations and their configuration requirements; and deployment/availability expectations beyond the initial single-tenant Docker Compose target.
