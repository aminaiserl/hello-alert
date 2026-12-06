<p align="center">
  <img src="docs/assets/banner.svg" alt="helloAlert: calm help for loud nights on call" width="100%">
</p>

<p align="center">
  <a href="https://github.com/aminaiserl/hello-alert/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/aminaiserl/hello-alert/actions/workflows/ci.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-ff5470"></a>
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white">
  <img alt="React" src="https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black">
  <img alt="PostgreSQL" src="https://img.shields.io/badge/PostgreSQL-17%20%2B%20pgvector-4169E1?logo=postgresql&logoColor=white">
  <img alt="Self-hosted" src="https://img.shields.io/badge/self--hosted-Docker%20Compose-2496ED?logo=docker&logoColor=white">
</p>

<p align="center">
  <b>A self-hosted alert and incident assistant for on-call engineers.</b><br>
  It pages whoever is on call, runs the incident with a live timeline, suggests runbook commands<br>
  from your team's own playbooks, and writes the postmortem while the incident is still happening.
</p>

<p align="center">
  <a href="#-quick-start">Quick start</a> ·
  <a href="#-features">Features</a> ·
  <a href="#-how-it-works">How it works</a> ·
  <a href="#-ai-on-your-terms">AI</a> ·
  <a href="#-development">Development</a> ·
  <a href="#-documentation">Docs</a>
</p>

---

> [!IMPORTANT]
> **helloAlert never runs commands.** The copilot only proposes commands taken from code blocks in your playbooks. You copy them, run them yourself, and record what happened.

## ✨ Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🔔 Alerts that find the right person</h3>
      Report an alert with a title, description, service and severity. The service's owning team is looked up for you, and the active on-call responder gets an in-app notification. If no one acknowledges it in time, it retries once and then escalates to the team owner.
    </td>
    <td width="50%" valign="top">
      <h3>📅 On-call rotations</h3>
      Ordered weekly rotations per team that hand off automatically at the team's own day, time and timezone. One-off overrides cover swaps and vacations, and a calendar shows the shifts ahead.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🚨 Incidents with a timeline</h3>
      Turn an alert into an incident or link several alerts to one. Every status change, note, severity change and copilot step lands on the incident timeline. Closing the incident closes its alerts.
    </td>
    <td valign="top">
      <h3>🧭 Runbook copilot</h3>
      Suggests the next steps and the exact shell commands from your team's Markdown playbooks, with placeholders filled from the alert, a rationale, a confidence level and a link to the playbook section it came from.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📝 A postmortem that writes itself</h3>
      A draft (summary, impact, detection, timeline, response, root cause, resolution, follow-ups) updates as the incident unfolds. Sections a person edited stay theirs. Approval needs two people: a responder, then the team owner.
    </td>
    <td valign="top">
      <h3>📚 Team knowledge that compounds</h3>
      Playbooks and approved postmortems are indexed (pgvector plus full-text search) and searched only within your team, so every incident makes the next one easier.
    </td>
  </tr>
</table>

## 🚀 Quick start

All you need is Docker.

```shell
docker compose up -d --build --wait
```

Then open **<http://localhost:8081>** and sign in as `admin` / `admin`.

> [!NOTE]
> The first build takes a while (on a small machine about 20 minutes, mostly downloading Gradle dependencies). Stop the stack with `docker compose down`.

<details>
<summary><b>Use your own admin credentials</b></summary>

<br>

Set `HELLOALERT_ADMIN_USERNAME` and `HELLOALERT_ADMIN_PASSWORD` before the first start. The administrator is created only when the database has none. The database volume is shared by every checkout, so if it already exists, reset it first with `docker compose down --volumes` (**this deletes all data**).

</details>

<details>
<summary><b>Take the guided tour with demo data</b></summary>

<br>

Start the stack with the dev profile and seed a demo team, users, services, an on-call rotation and playbooks:

```shell
docker compose -f compose.yaml -f compose.e2e.yaml up -d --build --wait
curl -u admin:admin -X POST http://localhost:8081/api/v1/dev/seed
```

The demo users and a walkthrough are in [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md#demo-data-dev-profile). Development only: every demo user's password is `demo`.

</details>

## 🔄 How it works

```mermaid
flowchart LR
    R([Reporter]) -->|reports| A[Alert]
    A -->|service → owning team| O{On call?}
    O -->|yes| N[🔔 Notify responder]
    O -->|no one on call| T[🔔 Notify whole team]
    N -.->|no ack in time| E[Retry, then team owner]
    N -->|acknowledge| I[Incident]
    I --> C[🧭 Copilot steps]
    C -->|you run it, record ran / failed / skipped| TL[(Timeline)]
    I --> TL
    TL --> P[📝 Postmortem draft]
    P -->|responder + owner approve| K[(Team knowledge)]
    K -.->|informs next time| C
```

| | Lifecycle |
|---|---|
| **Alert** | `Created → Acknowledged → Resolved → Closed` |
| **Incident** | `Open → Investigating → Resolved → Closed` |
| **Severity** | `1 Critical` · `2 High` · `3 Moderate` |

## 🤖 AI on your terms

helloAlert works without any LLM. AI features are **off by default** and become *limited*, not missing:

| Feature | Without an LLM | With an LLM (OpenAI) |
|---|---|---|
| Playbook search | Local embeddings + full-text search | Provider embeddings + full-text search |
| Runbook copilot | Best-matching playbook sections, placeholders unfilled | Ranked steps with filled placeholders, rationale and confidence |
| Postmortem draft | Timeline built from incident events, other sections left to people | All sections drafted and kept up to date |

Turning on an external provider needs an explicit administrator opt-in (`HELLOALERT_LLM_EXTERNAL_DATA_SHARING_ACKNOWLEDGED=true`), because incident and knowledge data will be sent to it. Model output is treated as untrusted: it is validated against a schema, commands are only ever rendered from stored playbook templates with safe placeholder values, and secrets are redacted before anything leaves the system. See [docs/LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md#llm) to set it up.

## 🏗️ Architecture

A **Kotlin/Spring Boot modular monolith** with hexagonal architecture (ports and adapters), plus a **React SPA**.

```text
┌──────────────────────┐      ┌──────────────────────────────────────────────┐      ┌───────────────────┐
│  web (nginx, :8081)  │ /api │  api (Spring Boot, :8080)                    │      │  PostgreSQL 17    │
│  React · Vite ·      │─────▶│  alerts · incidents · oncall · copilot ·     │─────▶│  + pgvector       │
│  shadcn/ui · TanStack│      │  postmortem · knowledge · teams · identity … │      │  (Flyway, jOOQ)   │
└──────────────────────┘      └──────────────────────────────────────────────┘      └───────────────────┘
```

| Layer | Stack |
|---|---|
| Backend | Kotlin 2.3 on JDK 21, Spring Boot 4, jOOQ, Flyway |
| Database | PostgreSQL 17 with pgvector |
| Frontend | React 19, TypeScript, Vite, Tailwind, shadcn/ui, React Router, TanStack Query |
| API | Contract-first [OpenAPI](docs/api/openapi.yaml) with a generated TypeScript client |
| Tests | JUnit with Testcontainers, shared contract tests for every port, Vitest, Playwright |
| Packaging | Docker Compose (`postgres`, `api`, `web`), with health checks |

Each module keeps its domain free of Spring, the database, HTTP and LLM SDKs, and modules talk only through each other's public application APIs.

## 🛠️ Development

<details open>
<summary><b>Backend</b> (JDK 21, Docker running for Testcontainers)</summary>

```shell
docker compose up -d postgres && ./gradlew bootRun   # API on :8080, admin/admin
./gradlew ktlintCheck build                           # lint, all tests, build (what CI runs)
./gradlew ktlintFormat                                # auto-format
```

</details>

<details open>
<summary><b>Frontend</b> (Node 22, from <code>frontend/</code>)</summary>

```shell
npm run dev        # :5173, proxies /api to :8080
npm run gen:api    # regenerate the client from docs/api/openapi.yaml
npm run lint && npm run format:check && npm run typecheck && npm test && npm run build
```

</details>

<details>
<summary><b>End-to-end tests</b> (Playwright)</summary>

```shell
docker compose -f compose.yaml -f compose.e2e.yaml up -d --build --wait
cd frontend
npm run e2e:install   # once
npm run e2e
```

The happy path walks the whole story as the demo users: report an alert, get notified, acknowledge, open an incident, run a copilot step, see it on the timeline and in the postmortem, then approve it as responder and owner.

</details>

Contributions follow **test-driven development** (failing test first) and never call a live LLM in tests. The full standards are in [ARCHITECTURE_AND_STANDARDS.md](docs/ARCHITECTURE_AND_STANDARDS.md).

## 📖 Documentation

| Document | What's inside |
|---|---|
| [LOCAL_DEVELOPMENT.md](docs/LOCAL_DEVELOPMENT.md) | Running it, configuration, demo data, tests, LLM setup |
| [ARCHITECTURE_AND_STANDARDS.md](docs/ARCHITECTURE_AND_STANDARDS.md) | Product rules, architecture, AI and security rules, TDD standards |
| [BUILD_PLAN.md](docs/BUILD_PLAN.md) | Work packages, module contracts, progress |
| [BACKLOG.md](docs/BACKLOG.md) | What comes next |
| [openapi.yaml](docs/api/openapi.yaml) | The REST API contract |

## 📄 License

[MIT](LICENSE) © 2026 aminaiserl
