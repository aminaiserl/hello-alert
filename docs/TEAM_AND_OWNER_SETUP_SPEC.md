# Teams and Owners — Draft Specification

Status: approved and implemented. Scope is limited to creating teams and their owner accounts.

## Existing project state

The application is a Spring Boot/Kotlin skeleton with no team, owner, identity, API, authorization, or persistence implementation. Project documentation says an instance administrator creates teams and assigns team owners. A team has exactly one owner. Team name and optional description are the agreed fields.

## Administrator assumption

- Assume the instance administrator account already exists by default with username `admin` and password `admin`.
- Changing the administrator password is explicitly deferred to a separate ticket.
- This task consumes the administrator identity for authorization; implementing login, administrator bootstrap, or password changes is outside the current scope.

## Behavior

- Only an authenticated instance administrator can create a team and its owner account.
- A team has a required name and optional description.
- Each team has exactly one owner. The owner account is created as part of this operation.
- Owner account creation requires email, full name, and a default password entered by the administrator.
- Team creation, owner account creation, and owner assignment happen together: if any part is invalid or cannot be saved, none is created.
- Team records are soft-deleted and retained for history.
- This scope does not include creating non-owner users, team membership management, deputy roles, schedules, or other team features.

## API

`POST /api/v1/teams` requires HTTP Basic authentication as the default administrator. It accepts:

```json
{
  "name": "Payments",
  "description": "Payment processing",
  "owner": {
    "email": "owner@example.com",
    "fullName": "Taylor Owner",
    "defaultPassword": "provided-by-admin"
  }
}
```

On success it returns `201 Created` with the team and owner IDs and public owner details. The password is never returned. Invalid fields return `400`; an active team name or owner email already in use returns `409`; unauthenticated requests return `401`.

The initial adapter stores teams and owner accounts in memory. Records are lost when the application restarts; durable persistence is not configured in the project yet.

## Acceptance criteria

1. An instance administrator can create a team and its owner account in one operation, providing the owner's email, full name, and default password.
2. A non-administrator cannot create a team or owner account through this operation.
3. A team cannot be created without exactly one owner account.
4. Failed creation leaves no partial team or owner account.
5. Soft-deleted teams remain retained for history and are excluded from active teams.

Changing the administrator password is deferred to a separate ticket.
