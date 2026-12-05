# Local development

The development database is PostgreSQL, and database access uses jOOQ through Spring Boot's `DSLContext`.

Start PostgreSQL:

```shell
docker compose up -d postgres
```

Run the application:

```shell
./gradlew bootRun
```

Open the interactive API documentation at <http://localhost:8080/swagger-ui/index.html>. The generated OpenAPI document is available at <http://localhost:8080/v3/api-docs>.

The version-controlled API-first contract is `docs/api/openapi.yaml`. Update it before or alongside endpoint changes. Springdoc also generates a live description from the running controllers; that live description is useful for trying requests, while the YAML file is the reviewable contract in source control.

The default local connection is `jdbc:postgresql://localhost:5432/helloalert` with username and password `helloalert`. Override `DATABASE_URL`, `DATABASE_USERNAME`, and `DATABASE_PASSWORD` to connect to another database. Compose accepts `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, and `POSTGRES_PORT` overrides. The database data is kept in the `postgres_data` Docker volume.

To stop PostgreSQL while preserving its data, run `docker compose down`. To discard the local database, remove the volume with `docker compose down --volumes`.

The team creation endpoint stores teams and owner accounts through jOOQ in PostgreSQL. Flyway applies versioned schema migrations at startup. The in-memory store remains available for isolated application tests.

## Database image

Compose and the test suite use `pgvector/pgvector:pg17` (PostgreSQL 17 with the `vector` extension). If you have an old `postgres_data` volume from the plain `postgres:17-alpine` image, it stays compatible because the major version is the same.

## Authentication

On first start the application creates the instance administrator (`HELLOALERT_ADMIN_USERNAME`/`HELLOALERT_ADMIN_PASSWORD`, default `admin`/`admin`). The API uses HTTP Basic against database users. `GET /api/v1/me` returns the signed-in user and their teams.

## Frontend

Requires Node 22.

```shell
cd frontend
npm install
npm run dev        # http://localhost:5173, proxies /api to http://localhost:8080
```

`npm run gen:api` regenerates the typed API client from `docs/api/openapi.yaml`.

## Full stack with Docker Compose

```shell
docker compose up -d --build --wait   # builds the images, waits until every service is healthy
open http://localhost:8081            # sign in as admin/admin
docker compose down                   # stop; add --volumes to discard the database
```

Three services run: `postgres` (`pgvector/pgvector:pg17`, host port 5432), `api` (the Spring Boot jar on a JRE 21 image, internal port 8080, not published) and `web` (nginx serving the built SPA on host port 8081, with client-side route fallback, proxying `/api/` to `api`). The API is healthy when `/actuator/health/readiness` answers. Change the web port with `WEB_PORT`, and the database and admin credentials with the same variables as above (`POSTGRES_*`, `HELLOALERT_ADMIN_*`). The LLM provider defaults to `none`; to use OpenAI, set `HELLOALERT_LLM_PROVIDER=openai`, `HELLOALERT_LLM_EXTERNAL_DATA_SHARING_ACKNOWLEDGED=true` and `OPENAI_API_KEY`. The image builds skip tests; CI runs them separately.

## End-to-end tests

Playwright tests live in `frontend/e2e/` (config `frontend/e2e/playwright.config.ts`) and run against a running stack:

```shell
docker compose up -d --build --wait
cd frontend
npm run e2e:install   # once: downloads headless Chromium
npm run e2e           # report in e2e/playwright-report/
```

`E2E_BASE_URL` (default `http://localhost:8081`), `E2E_ADMIN_USERNAME` and `E2E_ADMIN_PASSWORD` (default `admin`) point the tests elsewhere; for example `E2E_BASE_URL=http://localhost:5173 npm run e2e` runs them against `npm run dev` with `./gradlew bootRun`. Vitest ignores `e2e/`; lint, format and typecheck include it.

## Tests

`./gradlew ktlintCheck build` runs lint and all backend tests. Integration tests start PostgreSQL with Testcontainers, so Docker must be running. In `frontend/`, run `npm run lint && npm run format:check && npm run typecheck && npm test && npm run build`. CI (`.github/workflows/ci.yml`) runs the same checks on every push and pull request, plus an `e2e` job that builds the images, starts the stack with Compose and runs the Playwright tests (the report is uploaded when it fails).

## LLM

AI features are off by default (`HELLOALERT_LLM_PROVIDER=none`). In that mode embeddings use a local hashing model and chat-based features degrade gracefully. See `docs/BUILD_PLAN.md` (WP-A4) for the OpenAI settings.
