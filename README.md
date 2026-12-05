# helloAlert

A self-hosted alert and incident assistant for on-call engineers. It routes alerts to whoever is on call, runs incidents with a timeline, suggests runbook commands from your team's playbooks, and writes the postmortem as the incident happens. It never runs commands itself.

- Backend: Kotlin, Spring Boot, PostgreSQL (jOOQ, Flyway, pgvector)
- Frontend: React, TypeScript, Vite, shadcn/ui (`frontend/`)

## Quick start

Requires Docker.

```shell
docker compose up -d --build --wait
```

The first build takes a while (on a small machine, around 20 minutes, mostly downloading Gradle dependencies).

Open <http://localhost:8081> and sign in as `admin` / `admin`. To use other credentials, set `HELLOALERT_ADMIN_USERNAME` and `HELLOALERT_ADMIN_PASSWORD` before the first start: the administrator is created only when the database has none. The database volume is shared by every checkout, so if it already exists, reset it with `docker compose down --volumes` (this deletes all data) before changing them. Stop with `docker compose down`.

For a guided tour with demo data (a team, users, services, an on-call rotation and playbooks), start the stack with the dev profile, `docker compose -f compose.yaml -f compose.e2e.yaml up -d --build --wait`, and run `curl -u admin:admin -X POST http://localhost:8081/api/v1/dev/seed`; the demo users and the tour are in [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md#demo-data-dev-profile). Development only: every demo user's password is `demo`.

Without an LLM provider (the default), AI features are limited rather than off: playbook search uses local embeddings plus full-text search, the copilot falls back to the best-matching playbook sections with their placeholders unfilled, and the postmortem draft keeps a timeline built from incident events while the other sections stay for people to write. To use OpenAI, see [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md).

## Documentation

- [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md): running it, configuration, tests and end-to-end tests
- [docs/ARCHITECTURE_AND_STANDARDS.md](docs/ARCHITECTURE_AND_STANDARDS.md): product rules, architecture, standards
- [docs/BUILD_PLAN.md](docs/BUILD_PLAN.md): roadmap and progress
- [docs/api/openapi.yaml](docs/api/openapi.yaml): API contract
