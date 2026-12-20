# Phase E & F — Simple Tier Golden-Master Report & Cutover Note

## 1. Golden-Master Comparison Summary (Simple Tier)

| Scenario | Legacy Expected (`STATUS / OUTCOME`) | Target Result | Parity Status |
|---|---|---|---|
| `WF-01 HAPPY` | `COMPLETED / VALID` | `COMPLETED / VALID` (`address_validation.outcome = VALID`, `normalized_address = "1 MAIN ST, SPRINGFIELD 12345"`) | **Exact Match** (unit + Temporal test + live Docker `ORD-E2E-10`) |
| `WF-01 REJECT` | `COMPLETED / INVALID_ADDRESS` | `COMPLETED / INVALID_ADDRESS` (`address_validation.outcome = INVALID`) | **Exact Match** (unit + Temporal test + live Docker `ORD-E2E-11`) |
| `WF-01 DOWNSTREAM_FAIL` | `FAILED / VALIDATION_UNAVAILABLE` | `FAILED / VALIDATION_UNAVAILABLE` (`address_validation` empty, 0 retries) | **Exact Match** (unit + Temporal test + live Docker `ORD-E2E-13`) |
| `WF-01 TIMEOUT` | `FAILED / VALIDATION_UNAVAILABLE` | `FAILED / VALIDATION_UNAVAILABLE` (500 ms CXF timeout, 0 retries) | **Exact Match** (unit + Temporal test + live Docker `ORD-E2E-12`) |
| `WF-02 HAPPY` | `COMPLETED / NOTIFIED` | `COMPLETED / NOTIFIED` (`notification_log` `SENT` + `RECEIVED` via `jms.NotificationQueue`) | **Exact Match** (unit + Temporal test + live Docker `ORD-E2E-10`) |
| `WF-02 DOWNSTREAM_FAIL` | `FAILED / NOTIFICATION_NOT_SENT` | `FAILED / NOTIFICATION_NOT_SENT` (`notification_log` `FAILED`) | **Exact Match on end state**; **accepted delta:** 3 bounded retries before `NOT_SENT` per ADR-002 |
| `WLS-INTAKE_HAPPY` | 1 intake row, forwarded with corr id | 1 `orders` row + `WF-01` & `WF-02` `COMPLETED` | **Exact Match** (unit test + live Artemis `WEB-E2E-10`) |
| `WLS-INTAKE_DUPLICATE` | Legacy swallowed duplicate silently | Rejected explicitly (`DUPLICATE_ORDER` / form validation error) | **Intentional fix (`W-01`, `W-03`)** |
| `WLS-INTAKE_POISON` | Legacy acked & dropped malformed XML | Redelivered 3× and routed to Artemis `DLQ` (`MESSAGE_COUNT = 1`) | **Intentional fix (`W-01`)** |

## 2. Automated Verification Evidence
- **Legacy baseline (Docker `compose/docker-compose.legacy.yml`):**
  - `wli`: `SmokeTest OK`, `39 runs, 0 failed`, `compared 40 files, 0 difference(s)`, `restart-demo` passed.
  - `wls`: `6 scenarios, 0 failed`, `WLS golden diff: 0 differences`.
- **Target unit, CXF & codec tests (`eflow-web` on `maven:3.9-amazoncorretto-8`):** `8/8` tests passing (`AesGcmCredentialUtilTest`, `OrderXmlCodecTest`, `SimpleHandlersAndIntakeTest`).
- **Target Temporal workflow & Replay tests (`eflow-temporal-worker` on `maven:3.9-amazoncorretto-8`):** `5/5` tests passing (`AddressValidationWorkflowTest` incl. `WorkflowReplayer.replayWorkflowExecution`, `OrderNotificationWorkflowTest` incl. `WorkflowReplayer.replayWorkflowExecution`).
- **Live Docker Compose stack (`eflow-web/docker/docker-compose.yml`):** All 7 containers running & healthy (`postgres`, `artemis`, `temporal`, `temporal-ui`, `downstream-sim`, `eflow-web`, `eflow-worker`); all 13 schema tables created automatically on clean Postgres volume; UI form, CXF SOAP calls, Temporal executions, Artemis queues, and DLQ verified live.

## 3. Simple-Tier Cutover & Rollback Note (Phase F)
- **Cutover strategy (stateless/short-lived Simple tier):** `WF-01` and `WF-02` are short-lived (< 2 s). Drain legacy `jms.WebOrderQueue` and `jms.OrderQueue` consumers until queue depth = 0, switch upstream producer / bridge target to Artemis `jms.WebOrderQueue`, and verify `notification_log` + `DLQ` depths.
- **Rollback:** Point upstream producers back to WebLogic JMS (`legacy-broker` on `61617`); any in-flight `WF-01`/`WF-02` Temporal executions complete within seconds on `eflow-worker` with zero lost database state.
