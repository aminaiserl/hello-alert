# helloAlert

A self-hosted alert and incident assistant for on-call engineers. It routes alerts to whoever is on call, runs incidents with a timeline, suggests runbook commands from your team's playbooks, and writes the postmortem as the incident happens.

- Backend: Kotlin, Spring Boot, PostgreSQL (jOOQ, Flyway, pgvector)
- Frontend: React, TypeScript, Vite, shadcn/ui (`frontend/`)

See [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md) to run it, [docs/ARCHITECTURE_AND_STANDARDS.md](docs/ARCHITECTURE_AND_STANDARDS.md) for the design, and [docs/BUILD_PLAN.md](docs/BUILD_PLAN.md) for the roadmap.
