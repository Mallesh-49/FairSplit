# FairSplit backend

This Maven project is the Spring Boot REST API. It keeps HTTP handling,
business logic, and persistence in the backend; the React client will be added
separately in a later phase.


## safe pass
## e4061ae2-4328-4599-9938-17fc6ed7101d

## Structure

```text
backend/
  pom.xml
  src/
    main/
      java/com/fairsplit/FairSplitApplication.java
      resources/application.yml
    test/
      java/com/fairsplit/FairSplitApplicationTests.java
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
configuration protects endpoints until Phase 5 replaces it with FairSplit's
JWT-based security. The health endpoint is `/actuator/health` and is also
protected by that temporary configuration.

## Current scope

Phase 3 establishes the build, application entry point, configuration, and
smoke test. The next phase adds JPA entities and repositories mapped to the
database design. Do not set Hibernate to `create` or `update`; schema changes
must be deliberate and reviewed against `database/schema.sql`.