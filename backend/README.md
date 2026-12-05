# FairSplit backend

This Maven project is the Spring Boot REST API. It keeps HTTP handling,
business logic, and persistence in the backend. The React client and its local
development instructions are in [`../frontend/`](../frontend/README.md).


## Structure

```text
backend/
  pom.xml
  src/
    main/
      java/com/fairsplit/
        FairSplitApplication.java
        api/
          auth/
          groups/
          expenses/ (including recurring expense schedules)
          balances/
          settlements/
          invitations/
        config/
        domain/
        repository/
        service/
      resources/application.yml
    test/
      java/com/fairsplit/FairSplitApplicationTests.java
      java/com/fairsplit/repository/GroupMemberRepositoryTests.java
      java/com/fairsplit/service/
      resources/application-test.yml
```

The build includes Spring Web, Security, Data JPA, Validation, Mail, Actuator,
and the MySQL driver. H2 is test-only. The main profile uses MySQL and Hibernate's
`validate` mode, so the application will not silently create or modify tables.
The test profile uses an in-memory H2 database and does not connect to MySQL.

## Run and test

Run the smoke test from this directory:

```powershell
mvn test
```

Before starting the application, apply [`../database/schema.sql`](../database/schema.sql)
to a new MySQL database. For an existing installation, apply the recurring
expense schema migration described in [`../database/README.md`](../database/README.md).
Apply the migrations in order; if the recurring tables already exist, apply the
currency-type fix migration as well. Then configure these environment variables
in the local process or a secret manager:

- `FAIRSPLIT_DB_URL`, for example `jdbc:mysql://localhost:3306/fairsplit`
- `FAIRSPLIT_DB_USERNAME`, default `fairsplit_app`
- `FAIRSPLIT_DB_PASSWORD`, required; the application fails fast if it is missing
- `FAIRSPLIT_JWT_SECRET`, a Base64-encoded random key of at least 32 bytes
- `SERVER_PORT`, optional; defaults to `8080`
- `FAIRSPLIT_APP_URL`, optional; the frontend URL used in invitation links
- `FAIRSPLIT_EMAIL_ENABLED`, defaults to `false`; set to `true` to send invite emails
- `FAIRSPLIT_EMAIL_FROM`, sender address required when email delivery is enabled
- `FAIRSPLIT_SMTP_HOST`, required when email delivery is enabled
- `FAIRSPLIT_SMTP_PORT`, defaults to `587`
- `FAIRSPLIT_SMTP_USERNAME` and `FAIRSPLIT_SMTP_PASSWORD`, SMTP credentials
- `FAIRSPLIT_SMTP_AUTH`, defaults to `true`
- `FAIRSPLIT_SMTP_STARTTLS`, defaults to `true`
- `FAIRSPLIT_SMTP_SSL_ENABLED`, defaults to `false` (use for implicit TLS providers)

Keep SMTP credentials in local environment configuration or a secret manager;
never commit them. If email delivery is disabled, creating an email-bound
invitation still returns a shareable link, but does not send an email. If
delivery is enabled and SMTP fails, the API reports the failure and does not
keep the new invitation.
For invites sent to people outside your machine, set `FAIRSPLIT_APP_URL` to a
publicly reachable frontend URL; the default `http://localhost:5173` is only
useful for local development.

Generate a signing key locally in PowerShell and keep it in a secret manager or
local environment configuration (never commit it):

```powershell
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)
```

Register or log in with `POST /api/auth/register` or `POST /api/auth/login`.
Both return a bearer access token that expires after 15 minutes. Send it on
protected requests as `Authorization: Bearer <accessToken>`; log in again to
obtain a replacement token. The API currently exposes:

- Groups and active members: `/api/groups`
- Group expenses and balances: `/api/groups/{groupId}/expenses` and
  `/api/groups/{groupId}/balances`
- Group budgets: `/api/groups/{groupId}/budgets`
- Recent group activity: `/api/groups/{groupId}/activities`
- Recurring expense reminders: `/api/groups/{groupId}/recurring-expenses`
- Settlements: `/api/groups/{groupId}/settlements`
- Group invitations and invitation acceptance:
  `/api/groups/{groupId}/invitations` and `/api/invitations/accept`

Expenses can be created with `POST /api/groups/{groupId}/expenses`, edited with
`PUT /api/groups/{groupId}/expenses/{expenseId}`, and deleted with
`DELETE /api/groups/{groupId}/expenses/{expenseId}`. Only an active expense
creator, group owner, or group admin can edit or delete it. Deletion is soft:
the expense and split records remain for audit purposes, but deleted expenses
no longer appear in expense lists or affect balances.

Recurring expense reminders support weekly and monthly schedules. Create a
schedule with `POST /api/groups/{groupId}/recurring-expenses`, edit its template
and cadence with `PUT /api/groups/{groupId}/recurring-expenses/{id}`, confirm a
due occurrence with `POST /api/groups/{groupId}/recurring-expenses/{id}/confirm`,
or skip it with `POST /api/groups/{groupId}/recurring-expenses/{id}/skip`.
Creating or editing a schedule does not create an expense or affect balances.
Editing preserves the current next due date and start-date anchor; cadence and
template changes apply to future occurrences. Confirming a due occurrence
creates a normal expense; the expected due date and a row lock prevent duplicate
confirmations. The schedule creator, group owner, or admin can edit or cancel a
schedule; cancellation uses
`DELETE /api/groups/{groupId}/recurring-expenses/{id}`.

Group owners can assign or remove the `ADMIN` role with
`PATCH /api/groups/{groupId}/members/{memberUserId}/role` and a JSON `role`
(`ADMIN` or `MEMBER`). Owners and admins can remove regular members with
`DELETE /api/groups/{groupId}/members/{memberUserId}`; members can leave with
`DELETE /api/groups/{groupId}/members/me`. The current owner can transfer
ownership to another active member with `PATCH /api/groups/{groupId}/owner` and
`newOwnerUserId`; the former owner becomes an admin. Owners must transfer
ownership before leaving. Admins must be demoted by the owner before they can be
removed. A member cannot be removed or leave while they have a non-zero balance
or a pending settlement. Former admins who later rejoin through an invitation
return as regular members.

Group owners and admins can create or update one monthly spending limit per
currency with `PUT /api/groups/{groupId}/budgets`, using `currency` and
`monthlyLimit` in the request body, and remove one with
`DELETE /api/groups/{groupId}/budgets/{currency}`. Active members can list
budgets with `GET /api/groups/{groupId}/budgets`. Apply
[`../database/migrations/003_add_group_budgets.sql`](../database/migrations/003_add_group_budgets.sql)
to an existing database; budgets are informational and do not block expenses.

Active group members can read the latest 100 actions from
`GET /api/groups/{groupId}/activities`. The feed records expense, settlement,
recurring schedule, budget, membership, invitation, and ownership actions.
Activity entries are written in the same transaction as the action they
describe. Apply
[`../database/migrations/004_add_group_activities.sql`](../database/migrations/004_add_group_activities.sql)
to an existing database before starting the updated backend.

Protected group data is scoped to the authenticated user, and invitation and
settlement actions retain the authorization checks in their services. Health
checks remain available without a token at `/actuator/health`.

Then start the API:

```powershell
mvn spring-boot:run
```

The signing key is mandatory: the application will fail to start if it is
missing, invalid Base64, or shorter than 32 bytes. Use HTTPS in deployed
environments to protect bearer tokens in transit.

## Current scope

The backend exposes account registration/login and authenticated REST endpoints
for groups, members, expenses, recurring expense reminders, balances,
settlements, and invitations. Access
tokens use HS256 and expire after 15 minutes. Existing service rules enforce
active membership and action-specific authorization. Amounts use four decimal
places; split rounding remainders go to the participant with the lowest user
ID. The SQL schema remains the source of truth for database constraints;
production uses Hibernate's `validate` mode, while tests use an isolated H2
schema. Do not set Hibernate to `create` or `update`; schema changes must be
deliberate and reviewed against `database/schema.sql`.