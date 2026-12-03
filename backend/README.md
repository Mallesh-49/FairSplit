# FairSplit backend

This Maven project is the Spring Boot REST API. It keeps HTTP handling,
business logic, and persistence in the backend; the React client will be added
separately in a later phase.


## Structure

```text
backend/
  pom.xml
  src/
    main/
      java/com/fairsplit/
        FairSplitApplication.java
        domain/
        repository/
      resources/application.yml
    test/
      java/com/fairsplit/FairSplitApplicationTests.java
      java/com/fairsplit/repository/GroupMemberRepositoryTests.java
      resources/application-test.yml
```

The build includes Spring Web, Security, Data JPA, Validation, Actuator, and the
MySQL driver. H2 is test-only. The main profile uses MySQL and Hibernate's
`validate` mode, so the application will not silently create or modify tables.
The test profile uses an in-memory H2 database and does not connect to MySQL.

## Run and test

Run the smoke test from this directory:

```powershell
mvn test
```

Before starting the application, apply [`../database/schema.sql`](../database/schema.sql)
to MySQL and configure these environment variables in the local process or a
secret manager:

- `FAIRSPLIT_DB_URL`, for example `jdbc:mysql://localhost:3306/fairsplit`
- `FAIRSPLIT_DB_USERNAME`, default `fairsplit_app`
- `FAIRSPLIT_DB_PASSWORD`, with no password committed to this repository
- `SERVER_PORT`, optional; defaults to `8080`

Then start the API:

```powershell
mvn spring-boot:run
```

Spring Security is on the classpath, so Spring's temporary default security
configuration protects endpoints until it is replaced with FairSplit's
authentication. The generated development password is logged at startup and
must not be committed or used in production. The health endpoint is
`/actuator/health` and is also protected by that temporary configuration.

## Current scope

Phase 4 maps the database tables to JPA entities and Spring Data repositories.
The SQL schema remains the source of truth for database constraints; the
production profile uses Hibernate's `validate` mode and does not create or
modify tables. The H2 test profile creates an isolated schema for tests.

The next phase adds transactional services and business rules for groups,
expenses, splits, settlements, and invitations. Do not set Hibernate to
`create` or `update`; schema changes must be deliberate and reviewed against
`database/schema.sql`.