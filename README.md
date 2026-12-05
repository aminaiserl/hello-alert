# helloAlert

A self-hosted alert and incident assistant for on-call engineers. It routes alerts to whoever is on call, runs incidents with a timeline, suggests runbook commands from your team's playbooks, and writes the postmortem as the incident happens. It never runs commands itself.

- Backend: Kotlin, Spring Boot, PostgreSQL (jOOQ, Flyway, pgvector)
- Frontend: React, TypeScript, Vite, shadcn/ui (`frontend/`)

## Quick start

Requires Docker.

```shell
docker compose up -d --build --wait
```

Open <http://localhost:8081> and sign in as `admin` / `admin` (change it with `HELLOALERT_ADMIN_USERNAME` and `HELLOALERT_ADMIN_PASSWORD` before the first start). AI features are off until you configure an LLM provider. Stop with `docker compose down`.

## Documentation

- [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md): running it, configuration, tests and end-to-end tests
- [docs/ARCHITECTURE_AND_STANDARDS.md](docs/ARCHITECTURE_AND_STANDARDS.md): product rules, architecture, standards
- [docs/BUILD_PLAN.md](docs/BUILD_PLAN.md): roadmap and progress
- [docs/api/openapi.yaml](docs/api/openapi.yaml): API contract
