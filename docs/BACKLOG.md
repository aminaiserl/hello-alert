# MVP Backlog

Priorities: **P0** blocks the working vertical slice; **P1** is needed for a safe pilot; **P2** is an improvement after the first pilot. Estimates are intentionally omitted until integrations and acceptance criteria are clear.

## Epic 0 — Requirements and Foundations

- [ ] **P0** Define the MVP scenario, user roles, and expected assessment output.
- [ ] **P0** Approve the severity scale, escalation rules, and criteria for abstaining from a recommendation.
- [ ] **P0** Identify data sources for incidents, the service catalog, and on-call schedules; prepare a safe example dataset.
- [ ] **P0** Clarify authorization, audit, retention, deletion, and sensitive-data requirements.
- [ ] **P1** Define the target runtime environment and minimum operational requirements.

## Epic 1 — Application Skeleton and API

- [ ] **P0** Document hexagonal architecture, dependency direction, driving and driven ports, and module boundaries.
- [ ] **P0** Set up the test foundation for red-green-refactor TDD and shared ContractTest suites.
- [ ] **P0** Define how in-memory and production implementations are provided behind the same port for ContractTest runs.
- [ ] **P0** Define the `POST /api/v1/assessments` API contract and validation/error format.
- [ ] **P0** Add health/readiness endpoints and request correlation IDs.
- [ ] **P1** Add an OpenAPI specification and API compatibility rules.

## Epic 2 — Structured Incident Assessment

- [ ] **P0** Define the assessment schema: summary, service, symptoms, impact, start time/duration, severity, confidence, and unknown fields.
- [ ] **P0** Write behavior tests first, before production implementation; use minimal mocks and test Nullables/fixtures.
- [ ] **P0** Define the `IncidentAnalyzer` port and implement a deterministic test adapter.
- [ ] **P0** Implement the LLM adapter with constrained structured output, validation, timeouts, and failure handling.
- [ ] **P0** Return assessment rationale and explicit unknown values; do not present model output as verified fact.
- [ ] **P1** Build a labeled example set for extraction and classification evaluation.

## Epic 3 — Incident Store and Similar Cases (RAG)

- [ ] **P0** Clarify source formats and access rules for historical incidents.
- [ ] **P0** Define the document model: text, metadata, source, date, service, access permissions, and version.
- [ ] **P0** Define the `IncidentRetriever` port and implement search over controlled fixtures for the vertical prototype.
- [ ] **P1** Select and connect persistence/vector search after checking infrastructure constraints.
- [ ] **P1** Implement ingestion: normalization, chunking, embeddings, update/deletion, and source provenance.
- [ ] **P1** Return top-k results with relevant excerpts and source references.
- [ ] **P1** Evaluate retrieval on a query set; record relevance measures and failure cases.
- [ ] **P1** Add shared ContractTest suites for in-memory and production persistence/retrieval implementations.

## Epic 4 — Service Catalog and On-Call Context

- [ ] **P0** Define the minimum service, owner, dependency, and escalation-channel fields.
- [ ] **P0** Identify the on-call schedule source and define behavior when no current on-call contact is found.
- [ ] **P0** Define `ServiceCatalog` and `OnCallDirectory` ports and provide test adapters.
- [ ] **P1** Connect the approved catalog and schedule sources.
- [ ] **P1** Account for time zones, schedule freshness, and fallback routes.

## Epic 5 — Recommendations and Action Approval

- [ ] **P0** Implement deterministic rules for proposing an escalation route from available context.
- [ ] **P0** Return the recommendation, rationale, sources, unknown information, and required approval.
- [ ] **P0** Store a proposed action separately from its execution result.
- [ ] **P0** Implement approval/rejection of a specific unchanged action, with authorization checks and audit records.
- [ ] **P0** Block execution without valid approval and prevent duplicate execution.
- [ ] **P1** Connect one target system for incident creation or escalation after the integration is agreed.
- [ ] **P1** Show execution results and errors so the on-call engineer can understand the next step.

## Epic 6 — Security, Observability, and Pilot

- [ ] **P0** Agree on and implement the minimum authentication and authorization model.
- [ ] **P0** Keep secrets and sensitive data out of logs; define retention for input descriptions and results.
- [ ] **P1** Add latency and failure metrics for LLM, retrieval, and external adapters.
- [ ] **P1** Prepare end-to-end scenarios: low confidence, no similar cases, unknown service, no on-call contact, LLM failure, and repeated approval.
- [ ] **P1** Have a human review results on the test set and agree on quality thresholds before the pilot.
- [ ] **P2** Prepare run, configuration, backup, and dependency-failure instructions.

## First Vertical Slice

Suggested order for the first working prototype: define the assessment contract and examples → assessment API → test analyzer → retrieval over fixture incidents → test service catalog and on-call adapters → recommendation with sources → persist a pending action and approve it through a mock executor. Then replace adapters with approved external integrations and meet the pilot criteria.

## MVP Acceptance Criteria

- An on-call engineer can submit a description and receive a validated structured assessment.
- Similar history is returned with sources, or the system clearly says that no suitable data was found.
- The escalation recommendation uses known rules and available data; uncertainty is visible to the user.
- No consequential action executes without explicit approval from an authorized user.
- Approval, rejection, and action results are audited; retries do not cause repeated execution.
- Quality is evaluated against an agreed example set and thresholds before pilot use.
