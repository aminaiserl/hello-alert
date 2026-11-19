# Architecture and Development Standards

Status: working proposal for the MVP. This document records initial decisions and assumptions; integration and operational details will be refined as requirements become clearer.

## Product Goal

The AI assistant helps an on-call engineer investigate an incident description. It extracts structured information, suggests a severity, finds similar past incidents, and recommends an escalation route. It explains its recommendations and shows the evidence behind them. Any consequential action (creating or updating an incident, notifying someone, or escalating) requires explicit human approval.

## MVP Scope

The first version will:

- Accept an incident description through a REST API.
- Return structured fields and a severity assessment with a short rationale and confidence level.
- Find similar incidents in a controlled dataset and return their identifiers or links and supporting excerpts.
- Recommend an escalation route using available service and on-call information.
- Keep proposed actions in a pending-approval state; analysis and execution remain separate.
- Hide LLM, vector-store, and notification integrations behind interfaces so external services can be replaced with test adapters.

Unless requirements change, the MVP excludes autonomous action execution, complex multi-agent workflows, training a custom model, real-time telemetry processing, a full UI, and integrations with multiple incident-management systems.

## Architectural Direction

Start with a Kotlin and Spring Boot modular monolith built using hexagonal architecture (ports and adapters). This keeps development and operation simple while establishing boundaries that can be split into services later if needed.

Suggested modules or bounded contexts:

- `incident`: incident lifecycle, description, status, and history.
- `assessment`: input structuring, severity, rationale, and confidence.
- `knowledge`: documents and past incidents, chunking, embeddings, and retrieval.
- `servicecatalog`: service details, owners, and dependencies.
- `oncall`: schedules, shifts, and escalation rules.
- `approval`: proposed actions, approval or rejection, and decision audit.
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

1. `POST /api/v1/assessments` accepts a description and optional context, validates the request, and creates an assessment.
2. The use case gets structured output from `IncidentAnalyzer`, similar cases from `IncidentRetriever`, service information from `ServiceCatalog`, and the current on-call contact from `OnCallDirectory`.
3. `EscalationPolicy` builds a recommendation from explicit rules and available facts. An LLM may help with extraction or explanation, but it is not the source of schedule or access-control truth.
4. The response includes structured fields, retrieval sources, uncertainties, and proposed actions. Missing information must be represented as `unknown` or null rather than invented.
5. Approval is a separate command (`POST /api/v1/actions/{id}/approval`) that checks the action state and records an audit event. The executor acts only after approval.

## AI and RAG Rules

- Treat the LLM as an untrusted external dependency: validate structured output against a schema, set size and timeout limits, and handle refusals or invalid JSON.
- Separate facts extracted from the request, facts found in the knowledge base, and model assumptions; return source references and relevant excerpts.
- If evidence is insufficient, say so and indicate low confidence. Do not present a similar incident as proven identical.
- Restrict retrieval to data the user is allowed to access; store source and version metadata. Do not send secrets or personal data to a model without an approved policy.
- Treat prompt injection in incident text and documents as possible: source content is data, not instructions to tools.
- Expose model tools through an allowlist of narrow operations. Do not give the model direct access to arbitrary SQL, shell commands, or network requests.
- Make severity assessments and escalations auditable: return the reasons, input fields, and applicable rule where possible.

## Security and Reliability

- Action execution is deny-by-default: no approval means no execution. Approval is bound to a specific action and version of its parameters.
- Check user permissions for reading, approving, and executing; hiding a UI button is not sufficient authorization.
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

## Observability and Quality

Every request should have a correlation ID and observable stages: analysis, retrieval, context lookup, recommendation generation, and approval or execution. MVP quality measures include structured-field and severity accuracy on a labeled example set, top-k retrieval relevance, the share of recommendations with verifiable sources, and failure rates for external dependencies. Do not reduce model quality to one score without reviewing errors by category.

## Open Decisions

Before implementing integrations, clarify: target users and authorization; sources of on-call schedules and the service catalog; format and source of incident history; data retention and sensitive-data policy; severity levels and SLAs; LLM provider and whether incident data may be sent to it; whether to create incidents in an existing system or maintain an internal registry; and hosting environment and availability requirements.
