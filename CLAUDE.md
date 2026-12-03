# helloAlert — agent guide

Self-hosted alert and incident assistant: a Kotlin/Spring Boot API (root Gradle project) and a React SPA (`frontend/`).

Read before working:
- `docs/ARCHITECTURE_AND_STANDARDS.md`: product rules, architecture, TDD standards.
- `docs/BUILD_PLAN.md`: work packages, module ownership, cross-module contracts, conventions.

## Commands

Backend (JDK 21, Docker must be running for Testcontainers):
- `./gradlew ktlintFormat`: auto-format Kotlin
- `./gradlew ktlintCheck build`: lint, all tests, build (this is what CI runs)
- `./gradlew test --tests '*SomeTest*'`: run a subset
- `docker compose up -d postgres && ./gradlew bootRun`: run locally (admin/admin)

Frontend (Node 22; with nvm: `source ~/.nvm/nvm.sh && nvm use 22`), from `frontend/`:
- `npm run gen:api`: regenerate `src/api/schema.d.ts` from `docs/api/openapi.yaml` (commit the result)
- `npm run lint && npm run format:check && npm run typecheck && npm test && npm run build`: what CI runs
- `npm run format`: auto-format
- `npm run dev`: dev server on :5173, proxying `/api` to :8080

## Non-negotiables
- TDD: write the failing test first. LLM calls are always faked in tests.
- Stay inside your module's folders, OpenAPI anchors and migration range (see BUILD_PLAN).
- Never log incident, alert, playbook or postmortem free text, or secrets.
- The system never executes commands. Copilot commands must come from playbook code blocks.
