# Local development database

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
