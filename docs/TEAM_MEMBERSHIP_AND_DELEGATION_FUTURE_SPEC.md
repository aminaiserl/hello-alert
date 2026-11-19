# Team Membership and Delegation — Future Scope Draft

Status: retained for future planning. This is not part of the current team-and-owner implementation scope and is not approved for implementation.

This document preserves the broader team-management ideas discussed while scoping `TEAM_AND_OWNER_SETUP_SPEC.md`. It is intentionally separate so the current implementation remains limited to creating teams and owner accounts.

## Future behavior proposal

### Accounts, teams, and roles

- Users have local accounts and may belong to multiple teams.
- Team membership is a separate, team-scoped record.
- Candidate roles are `OWNER`, `DEPUTY`, and `RESPONDER`.
- A team has exactly one owner. A deputy is not a second owner.
- Team names are required; descriptions are optional. Active names may be unique case-insensitively after trimming.
- Teams, users, and memberships use soft deletion so history is retained. Deleted records do not grant access or appear in ordinary active listings.

### Membership management

- Team owners create/add user accounts for their own team, assigning responder or deputy role.
- Adding an email that already has an account should reuse the account and add or reactivate its membership rather than create a duplicate account.
- Owners may change responder/deputy roles and deactivate memberships in their own team.
- The sole owner cannot be removed or demoted without an atomic ownership transfer.
- The owner’s ability to deactivate a global account versus only a team membership needs a product decision; the safer proposal is team-membership-only.

### Delegation

- Owners may create deputies to delegate membership management and schedule management.
- Whether every deputy receives both permissions by default or permissions are granted separately needs a product decision.
- Deputies cannot create teams, create other deputies, transfer ownership, or archive teams unless a future decision explicitly changes that boundary.

### Team lifecycle and ownership

- Only the instance administrator creates and archives teams.
- A team must always have exactly one active owner.
- Ownership transfer is an explicit atomic operation. Whether only the administrator can transfer ownership or the current owner can initiate it needs a product decision.
- Whether an archived team's name can be reused needs a product decision.

## Future API concepts (not approved)

- Add or create a team member.
- Change a member's role.
- Soft-deactivate a team membership.
- Transfer team ownership.
- Soft-archive a team.
- List team members and inspect team history.

Routes, request fields, and response/error formats should be designed when this scope is prioritized. The repository currently has no established REST API convention or persistence adapter.

## Decisions carried forward

1. Deputy permissions: both membership and schedules by default, or separately granted?
2. Can an owner add an existing account by email, and what account-creation/credential flow should be used for a new member?
3. Can an owner deactivate a global user account, or only their membership in that team?
4. Who can initiate/complete ownership transfer?
5. Can an archived team name be reused?
6. What audit/history view is needed for soft-deleted users, memberships, and teams?

## Architecture guidance for future implementation

- Follow the hexagonal boundaries in `ARCHITECTURE_AND_STANDARDS.md`.
- Enforce role checks in application/service logic, not only in a UI or controller.
- Apply soft-delete filters to ordinary reads and authorization checks while retaining records for authorized history.
- Add behavior-focused tests for authorization, account reuse, role changes, ownership invariants, and soft deletion before production code.
