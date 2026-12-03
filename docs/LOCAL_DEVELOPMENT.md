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

## Tests

`./gradlew ktlintCheck build` runs lint and all backend tests. Integration tests start PostgreSQL with Testcontainers, so Docker must be running. In `frontend/`, run `npm run lint && npm run format:check && npm run typecheck && npm test && npm run build`. CI (`.github/workflows/ci.yml`) runs the same checks on every push and pull request.

## LLM

AI features are off by default (`HELLOALERT_LLM_PROVIDER=none`). In that mode embeddings use a local hashing model and chat-based features degrade gracefully. See `docs/BUILD_PLAN.md` (WP-A4) for the OpenAI settings.
