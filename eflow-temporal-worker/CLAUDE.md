# CLAUDE.md - eflow-temporal-worker working agreement

## Project
- Legacy source (read-only): `../eflow-legacy-wli` and `../eflow-legacy-wls`. Never edit legacy files; record findings in `../migration-docs`.
- Target: `eflow-temporal-worker` (WildFly 26.1 on Amazon Corretto 8, Java 8 language level), Temporal Java SDK 1.25.2, Log4j2.

## Rules Claude must follow
1. Plan before code: write the plan in `../migration-docs` first and wait for human approval.
2. Behaviour is the contract: golden files in `../eflow-legacy-wli/golden` are the reference.
3. Determinism rule: Workflow code must have NO system clock, `Random`, threads, direct I/O, HTTP, JMS, or database access.
4. Thin activities only: every Activity implementation performs exactly one synchronous REST call to `eflow-web` and returns the result. No SQL, no JMS, no business decisions, no hand-written retry loops.
5. Idempotency & timeouts: every Activity call must configure deliberate `StartToCloseTimeout` and `RetryOptions`.
6. Build and test: `mvn test` (including `TestWorkflowEnvironment` scenario tests and Replay tests) and `mvn package` must pass on Java 8.
