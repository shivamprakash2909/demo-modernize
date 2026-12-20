# CLAUDE.md - eflow-web working agreement

## Project
- Legacy source (read-only): `../eflow-legacy-wli` and `../eflow-legacy-wls`. Never edit legacy files; record findings in `../migration-docs`.
- Target: `eflow-web` (WildFly 26.1 on Amazon Corretto 8, Java 8 language level), PostgreSQL 15, ActiveMQ Artemis 2.31.2, Temporal Java SDK client, Apache CXF 3.5.x, JAXB, Log4j2.

## Rules Claude must follow
1. Plan before code: write the plan in `../migration-docs` first and wait for human approval.
2. Behaviour is the contract: golden files in `../eflow-legacy-wli/golden` and `../eflow-legacy-wls/golden` are the reference.
3. Handler rule: ALL business logic (DB reads/writes, SOAP calls, decisions, JMS publishes) lives in a Handler inside `eflow-web`. Activity implementations in `eflow-temporal-worker` contain zero business logic.
4. Signals do not go through handlers: web controllers and Artemis listeners validate inputs and signal Temporal directly.
5. Database first, message second: never publish a JMS message before the corresponding DB write commits.
6. No secrets in files: credentials and encryption keys come strictly from environment variables / uncommitted `.env`.
7. Build and test: `mvn test` and `mvn package` must pass on Java 8 before committing.
