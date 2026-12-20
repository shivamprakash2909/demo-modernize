# eFlow Migration Workflow, Endpoints & Deliverables

> Source of truth: [ASSIGNMENT_EFlow_Migration_Project_WLS_WLI 2.docx](ASSIGNMENT_EFlow_Migration_Project_WLS_WLI%202.docx), [WORKFLOW-CATALOGUE.md](eflow-legacy-wli/WORKFLOW-CATALOGUE.md), [LEGACY-DEBT.md](eflow-legacy-wli/LEGACY-DEBT.md), and [LEGACY-DEBT-WLS.md](eflow-legacy-wls/LEGACY-DEBT-WLS.md).
>
> **Core Rule:** Keep `eflow-legacy-wli` and `eflow-legacy-wls` read-only. Migrate into two target repositories (`eflow-web` and `eflow-temporal-worker`) plus `migration-docs/`, proving behavioural parity against all **39 WLI** and **6 WLS** golden masters.

---

## 1. Target Repositories & Stack

| Repository / Folder | Target Stack & Responsibilities |
|---|---|
| `eflow-web` | WildFly 26.1 on Amazon Corretto 8 (Java 8), Maven, Spring MVC + REST, **Handlers** (all business logic, PostgreSQL DAOs, SOAP CXF 3.5.x + JAXB clients, Artemis publishers), Artemis JMS listeners, Kafka 3.x manual-commit consumer, Temporal `WorkflowClient` (start / signal / query), vanilla HTML5/CSS/JS UI, PostgreSQL schema/seed scripts, Dockerfile, full-stack `docker-compose.yml`. |
| `eflow-temporal-worker` | WildFly 26.1 on Amazon Corretto 8 (Java 8), Maven, Temporal Java SDK, Workflow interfaces & implementations, child workflows, Saga compensations, Activity interfaces & **thin** Activity implementations (1 synchronous REST call to `eflow-web` each — no DB, no JMS, no business rules), worker bootstrap & health endpoint, Dockerfile. |
| `migration-docs/` | Node census, dependency map, debt register mapping, plan, ADRs (Appendix A conflicts), workflow translation notes, cutover runbook (50-instance rehearsal), golden-master diff report, and graded `claude-ledger.md`. |

---

## 2. Workflows & Platform Tracks to Complete

### 2.1 Simple Tier (Week 1)

| Item | Workflow / Scope | Golden Scenarios (Expected `STATUS / OUTCOME`) | Target Temporal Constructs & Handlers |
|---|---|---|---|
| **S-A** | **WF-01 AddressValidation** (12 legacy nodes, sync) | `HAPPY` (`COMPLETED/VALID`)<br>`REJECT` (`COMPLETED/INVALID_ADDRESS`)<br>`DOWNSTREAM_FAIL` (`FAILED/VALIDATION_UNAVAILABLE`)<br>`TIMEOUT` (`FAILED/VALIDATION_UNAVAILABLE`) | Single workflow; `validateAddress` (**no retry**, matching legacy) → `ValidateAddressHandler` (SOAP CXF); `saveValidation` → `SaveAddressValidationHandler` (idempotent DB write); catch exception → `UNAVAILABLE`. |
| **S-B** | **WF-02 OrderNotification** (6 legacy nodes, async one-way) | `HAPPY` (`COMPLETED/NOTIFIED`)<br>`DOWNSTREAM_FAIL` (`FAILED/NOTIFICATION_NOT_SENT`) | Single workflow; `publishNotification` (bounded retry) → `PublishOrderNotificationHandler` (write `notification_log` first, publish to Artemis `Notification` queue second; surface publish failure as business `NOT_SENT`). |
| **S-C** | **Platform Foundation** (shared) | Smoke tests + contract tests | Ant → Maven; JDK 1.6 → Corretto 8; Axis 1.4 → Apache CXF 3.5.x; Castor → JAXB; DES/hard-coded key → AES-GCM via env var; `double` money → `BigDecimal`; Log4j 1.x → Log4j2; WebLogic JNDI → Spring injection; H2 → PostgreSQL. |
| **S-D** | **WLS Order Intake** (`OrderIntakeMdb` + `OrderServiceBean`) | `WLS-INTAKE_HAPPY`<br>`WLS-INTAKE_DUPLICATE`<br>`WLS-INTAKE_POISON` | Replace MDB + JNDI lookup with one injected Artemis listener in `eflow-web` consuming `Order intake` (`jms.OrderQueue` / `jms.WebOrderQueue`). Use `orderNumber` as `workflowId`, reject duplicates while running, route unparseable payloads to dead-letter address (fixing legacy `W-01` swallow-and-ack). |

### 2.2 Medium Tier (Week 2)

| Item | Workflow / Scope | Golden Scenarios (Expected `STATUS / OUTCOME`) | Target Temporal Constructs & Handlers |
|---|---|---|---|
| **M-A** | **WF-03 CreditCheckApproval** (14 legacy nodes) | `HAPPY` (`COMPLETED/APPROVED`)<br>`LOW_AMOUNT` (`COMPLETED/APPROVED`)<br>`HIGH_AMOUNT` (`COMPLETED/REFERRED`)<br>`REJECT` (`COMPLETED/DECLINED`)<br>`RETRY` (`COMPLETED/APPROVED`)<br>`DOWNSTREAM_FAIL` (`FAILED/CREDIT_UNAVAILABLE`) | Plain Java `if/else` on amount thresholds; `checkCredit` with Temporal `RetryOptions` (max 3, backoff) → `CheckCreditHandler` (SOAP); `setCreditStatus` → `SetCreditStatusHandler`; `publishCreditResult` → `PublishCreditResultHandler`. Separate non-retryable business decline from retryable SOAP/infra fault. |
| **M-B** | **WF-04 InventoryReservation** (9 legacy nodes) | `HAPPY` (`COMPLETED/RESERVED`)<br>`OUT_OF_STOCK` (`COMPENSATED/OUT_OF_STOCK`) | Loop over line items calling `reserveItem` → `ReserveInventoryItemHandler` (out-of-stock is non-retryable business failure); register `Saga` compensation `releaseItem` → `ReleaseInventoryItemHandler` **after** each reserve succeeds; `confirmReservations` → `ConfirmReservationsHandler`; LIFO undo on out-of-stock. |
| **M-C** | **WF-09 VoipSendMessage** (12 legacy nodes, extended in target) | **Legacy 5 goldens:**<br>`HAPPY` (`COMPLETED/MESSAGE_SENT`)<br>`TRANSIENT` (`COMPLETED/MESSAGE_SENT`)<br>`FREEZE_UNFREEZE` (`COMPLETED/MESSAGE_SENT`)<br>`FREEZE_CANCEL` (`CANCELLED/CANCELLED_WHILE_FROZEN`)<br>`TASK_TIMEOUT` (`FAILED/TASK_TIMEOUT`)<br>**+ Extended target behaviour (Sec 5.2)** | **Step 1:** Migrate the 5 legacy goldens (1 task wait + timeout, 3 send retries, freeze/unfreeze/cancel).<br>**Step 2:** Extend to full spec: deterministic `workflowId` from `processSequenceNumber`; reusable create/wait/complete block for `"Auto Initialize"` and `"Send <SEND_MESSAGE>"`; idempotent `taskCompleted` signal (ignore blank/duplicate, handle early arrival via completed set); max **5 retries** → `FROZEN` → wait `unfreeze` (reject if not frozen); 1 required `Workflow.getVersion` usage.<br>**Handlers:** `InsertDefaultTasksHandler`, `CreateAutomatedTaskHandler`, `ReadProcessAttributeHandler`, `MarkTaskCompleteHandler`, `MarkProcessCompleteHandler`, `MarkProcessFrozenHandler`, `RemoveDefaultTasksHandler`, `PostStatusEventHandler`.<br>**Replacements:** Artemis queue listener for `VOIP task completed` → signal; SOAP status calls (`PostStatusEventHandler`) replacing TIBCO RV on `COMPLETED`/`FROZEN` notifying both former subscribers; Kafka 3.x consumer (consumer group, manual commit after accepted start, dedup by `processSequenceNumber`). |

### 2.3 Complex Tier (Weeks 3–4)

| Item | Workflow / Scope | Golden Scenarios (Expected `STATUS / OUTCOME`) | Target Temporal Constructs & Handlers |
|---|---|---|---|
| **C-A** | **WF-05 ServiceProvisioning** (12 legacy nodes) | `HAPPY` (`COMPLETED/PROVISIONED`)<br>`TIMEOUT` (`COMPLETED/PROVISIONED_PARTIAL`)<br>`DOWNSTREAM_FAIL` (`FAILED/PROVISIONING_FAILED`) | Fan out 3 async `sendRequest` calls (`SendProvisioningRequestHandler` to network/billing/CRM request queues); wait on `provisioningReply` signals with per-branch durable timers; explicit quorum join (3/3 = `PROVISIONED`, 2/3 = `PROVISIONED_PARTIAL`, <2 = `FAILED`); `SetProvisioningStatusHandler` + callback publish. Handle early, late, and duplicate replies. |
| **C-B** | **WF-06 ManualApproval** (10 legacy nodes) | `HAPPY` (`COMPLETED/APPROVED`)<br>`REJECT` (`COMPLETED/REJECTED`)<br>`TIMEOUT` (`COMPLETED/EXPIRED`)<br>`CANCEL` (`CANCELLED/CANCELLED_BY_REQUEST`)<br>`REASSIGN` (`COMPLETED/APPROVED`)<br>`RESTART` (`COMPLETED/APPROVED`) | `CreateApprovalTaskHandler`; signals (`approve`, `reject`, `reassign`, `cancel`); query for live task state; chained durable `Workflow.await` timers for reminder → escalation → expiry (`PublishApprovalNoticeHandler`); `SetApprovalStatusHandler`; **versioning drill** (add escalation-audit step while an instance is parked and prove old instance finishes on old path); survive worker kill/restart. |
| **C-C** | **WF-07 OrderToActivate** (29 legacy nodes, master process) + **Zero-Touch Bridge** | `HAPPY` (`COMPLETED/ACTIVATED`)<br>`HIGH_AMOUNT` (`COMPLETED/ACTIVATED`)<br>`REJECT` (`COMPENSATED/REJECTED`)<br>`CREDIT_DECLINED` (`COMPLETED/CREDIT_DECLINED`)<br>`OUT_OF_STOCK` (`COMPENSATED/ORDER_FAILED`)<br>`DOWNSTREAM_FAIL` (`COMPENSATED/ORDER_FAILED`)<br>`TIMEOUT` (`COMPLETED/ACTIVATED_PARTIAL`)<br>`CANCEL` (`CANCELLED/CANCELLED_BY_CUSTOMER`) | `RecordOrderReceivedHandler`; child workflows (`WF-03`, `WF-06` if above threshold, `WF-04`, `WF-05`) with typed inputs and deliberate `ParentClosePolicy`; `RegisterStepHandler` feeding `Saga` (reverse credit hold, release inventory, deprovision); `cancel` signal cancelling active `CancellationScope` so Saga undo runs even when cancelled; status query; `ActivateServiceHandler`, `MarkOrderFinalHandler`, final callback.<br>**Zero-touch bridge:** `legacy-broker` (ActiveMQ 5.x on `61617`) ↔ Artemis preserving `JMSCorrelationID`, `JMSReplyTo`, `JMSType`, `JMSPriority`, and custom headers bidirectionally. |
| **C-D** | **WF-08 StuckOrderSweeper** (7 legacy nodes) + **Cutover** | `HAPPY` (`COMPLETED/NOTHING_STUCK`)<br>`STUCK_ALERT` (`COMPLETED/SWEPT`)<br>`STUCK_TERMINATE` (`COMPLETED/SWEPT`) | Temporal `Schedule` querying visibility API (`ListWorkflowExecutions`) for idle orders; `RecordStuckAlertHandler` (DB alert + `Alert` queue); send `cancel` signal (so order Saga runs, fixing legacy raw kill `LEGACY-DEBT`).<br>**Cutover:** Written runbook for `WF-06` & `WF-07` (draining vs re-seeding vs dual-engine router), **50-instance live rehearsal**, and documented rollback. |

### 2.4 Legacy Defect Scenarios to Reproduce or Deliberately Upgrade (WLS)

| Scenario | Legacy Defect | Target Behaviour Required |
|---|---|---|
| `WLS-INTAKE_DUPLICATE` | `W-01`, `W-03`: duplicate swallowed & acked | Reject duplicate while workflow is running (`workflowId = orderNumber`); explicit error/outcome. |
| `WLS-INTAKE_POISON` | `W-01`: malformed XML acked & lost | Bounded redelivery → Artemis dead-letter address. |
| `WLS-RV_FANOUT`, `WLS-RV_NO_SUBSCRIBER` | `W-07`, `W-08`: fire-and-forget, silent subscriber loss | Replaced by explicit SOAP status service (`PostStatusEventHandler`), notifying both former subscribers with durable delivery/failure logging. |
| `WLS-KAFKA_CRASH_LOSS` | `W-09`: Kafka 0.8 auto-commit drops offsets `[1, 2]` on crash | Kafka 3.x consumer group with manual commit **only after** durable Temporal start + idempotent deduplication. |

---

## 3. Endpoints, Ports, Handlers & Messaging Contracts

### 3.1 Web Tier UI Endpoints (`eflow-web`, WildFly HTTP port `8081`)

Plain HTML5 + vanilla CSS + vanilla JS (no frontend framework; JS calls `eflow-web` JSON endpoints via `fetch`; forms submit via server-validated `POST`s; controllers call Temporal and redirect to status pages).

| Endpoint | Purpose | Track |
|---|---|---|
| `GET /eflow` | Dashboard: open orders, pending approvals, frozen processes, completed today | Medium |
| `GET /eflow/orders/new` | New order form (`orderNumber`, `customerAccount`, `serviceType`, repeating `SKU`+`qty`, `orderAmount`, `serviceAddress`, optional `scenarioSwitch`) | Simple (minimal), Medium |
| `GET /eflow/orders/status/{id}` | Order status: live workflow state via Temporal Query + DB `order_history` | Medium |
| `GET /eflow/orders/approve/{id}` | Manager approval screen (approve / reject / reassign actions) | Complex |
| `GET /eflow/voip/new` | VOIP process start form | Medium |
| `GET /eflow/voip/status/{id}` | VOIP process status (tasks, state, frozen marker) | Medium |
| `GET /eflow/operator` | Operator console: frozen processes, unfreeze button, stuck-order alerts | Complex |

*(Plus matching `POST` form handlers and `GET` JSON endpoints on `/eflow/...` consumed by the vanilla JS pages; JS never talks to Temporal directly.)*

### 3.2 Activity REST Endpoints (`eflow-web` ← `eflow-temporal-worker`)

`eflow-temporal-worker` calls synchronous REST endpoints on `eflow-web` (configured via web-tier base URL env var), passing a generic input map. Each controller delegates directly to its 1-to-1 Handler:

| Handler (`eflow-web`) | Triggering Activity (`eflow-temporal-worker`) | REST Path (`eflow-web:8081`) | Responsibility |
|---|---|---|---|
| `ValidateAddressHandler` | `validateAddress` | `POST /api/activities/address/validate` *(implemented)* | Call address SOAP service; return valid / invalid / fault |
| `SaveAddressValidationHandler` | `saveValidation` | `POST /api/activities/address/save` *(implemented)* | Idempotent DB write of validation result |
| `PublishOrderNotificationHandler` | `publishNotification` | `POST /api/activities/notification/publish` *(implemented)* | Write `notification_log`, publish to `Notification` queue (surface failure) |
| `CheckCreditHandler` | `checkCredit` | *(Medium)* | Call credit SOAP service |
| `SetCreditStatusHandler` | `setCreditStatus` | *(Medium)* | Update order credit status + `order_history` |
| `PublishCreditResultHandler` | `publishCreditResult` | *(Medium)* | Publish credit decision to `Credit result` queue |
| `ReserveInventoryItemHandler` | `reserveItem` | *(Medium)* | Idempotent stock decrement + reservation row; out-of-stock = business result |
| `ReleaseInventoryItemHandler` | `releaseItem` | *(Medium)* | Idempotent reservation release (Saga undo) |
| `ConfirmReservationsHandler` | `confirmReservations` | *(Medium)* | Mark reservations confirmed |
| `SendProvisioningRequestHandler` | `sendRequest` | *(Complex)* | Publish to network / billing / CRM request queue |
| `SetProvisioningStatusHandler` | `setProvisioningStatus` | *(Complex)* | Record full / partial / failed provisioning outcome |
| `CreateApprovalTaskHandler` | `createTask` | *(Complex)* | Insert row into `approval_tasks` |
| `SetApprovalStatusHandler` | `setApprovalStatus` | *(Complex)* | Record approved / rejected / expired + history |
| `PublishApprovalNoticeHandler` | `publishNotice` | *(Complex)* | Publish reminder & escalation notices (side notification: log error, never fail step) |
| `RecordOrderReceivedHandler` | *(Intake listener)* | — *(invoked in-process by `OrderIntakeListener`)* | Insert `orders` + `order_history` |
| `RegisterStepHandler` | `registerStep` | *(Complex)* | Record completed credit hold / inventory / provisioning step |
| `ActivateServiceHandler` | `activate` | *(Complex)* | Mark service active |
| `MarkOrderFinalHandler` | `markFinal` | *(Complex)* | Write final order status + history |
| `PostStatusEventHandler` | `postStatusEvent` | *(Medium)* | Call SOAP status service (replaces TIBCO RV) |
| `RecordStuckAlertHandler` | `recordAlert` | *(Complex)* | Insert `alerts` row + publish to `Alert` queue |
| `InsertDefaultTasksHandler` | `insertDefaultTasks` | *(Medium)* | VOIP: register placeholder tasks |
| `CreateAutomatedTaskHandler` | `createAutomatedTask` | *(Medium)* | VOIP: create named task |
| `ReadProcessAttributeHandler` | `readProcessAttribute` | *(Medium)* | VOIP: read attribute (e.g. `SEND_MESSAGE`) |
| `MarkTaskCompleteHandler` | `markTaskComplete` | *(Medium)* | VOIP: mark task completed |
| `MarkProcessCompleteHandler` | `markProcessComplete` | *(Medium)* | VOIP: mark process `COMPLETED` |
| `MarkProcessFrozenHandler` | `markProcessFrozen` | *(Medium)* | VOIP: mark process `FROZEN` |
| `RemoveDefaultTasksHandler` | `removeDefaultTasks` | *(Medium)* | VOIP: remove placeholder tasks |

### 3.3 Infrastructure & Service Endpoints / Ports (Section 10.6)

| Service | Host Port (Compose) | Container / Internal Port | Purpose / Endpoint |
|---|---|---|---|
| `postgres` | `5433` (`${POSTGRES_HOST_PORT:-5433}`) | `postgres:5432` | PostgreSQL 15 (`eflow`, `temporal`, `temporal_visibility` DBs) |
| `temporal` | `7233` | `temporal:7233` | Temporal auto-setup gRPC endpoint |
| `temporal-ui` | `8080` | `temporal-ui:8080` | Temporal Web UI (`http://localhost:8080`) |
| `eflow-web` | `8081` | `eflow-web:8080` | WildFly HTTP: `/eflow` UI, JSON/form endpoints, Activity REST endpoints (`http://localhost:8081`) |
| `eflow-worker` | `8082` | `eflow-worker:8080` | WildFly HTTP: health endpoint (`http://localhost:8082/health`) |
| `artemis` | `8161` / `61616` | `artemis:8161` / `61616` | Artemis management console (`http://localhost:8161`) + Core/AMQP broker (`tcp://localhost:61616`) |
| WildFly Admin | `9990` / `9991` | `9990` | WildFly management (`eflow-web` on `http://localhost:9990`, `eflow-worker` on `http://localhost:9991`) |
| `kafka` | `9092` *(Medium track)* | `kafka:9092` | Apache Kafka 3.x (KRaft) |
| `downstream-sim` | `8090` | `downstream-sim:8090` | Downstream SOAP (`/oms/services`) & health (`/health`) simulator |
| `legacy-broker` | `61617` / `8162` | `61616` / `8161` | ActiveMQ 5.x classic (legacy compose / Complex zero-touch bridge) |

### 3.4 Live Service Endpoints (Currently Implemented & Running)

| Service | Method & URL | Description |
|---|---|---|
| `eflow-web` | `GET http://localhost:8081/eflow` | Redirects to `/eflow/orders/new` |
| `eflow-web` | `GET http://localhost:8081/eflow/orders/new` | New order HTML form (Simple tier) |
| `eflow-web` | `POST http://localhost:8081/eflow/orders` | Validates & persists order, runs `WF-01` (+ `WF-02` if `VALID`), redirects to status page |
| `eflow-web` | `GET http://localhost:8081/eflow/orders/status/{id}` | Order status HTML page (loads live workflow state + DB history via fetch) |
| `eflow-web` | `GET http://localhost:8081/eflow/api/orders/{id}` | JSON status endpoint (order row, `order_history`, `address_validation`, `notification_log`, live `WF-01`/`WF-02` Temporal status) |
| `eflow-web` | `GET http://localhost:8081/eflow/health` | Web tier health JSON (`{"status":"UP","service":"eflow-web"}`) |
| `eflow-web` | `GET http://localhost:8081/eflow/static/eflow.css` & `/eflow.js` | Shared vanilla CSS & JS assets |
| `eflow-web` | `POST http://localhost:8081/api/activities/address/validate` | Internal activity REST endpoint → `ValidateAddressHandler` |
| `eflow-web` | `POST http://localhost:8081/api/activities/address/save` | Internal activity REST endpoint → `SaveAddressValidationHandler` |
| `eflow-web` | `POST http://localhost:8081/api/activities/notification/publish` | Internal activity REST endpoint → `PublishOrderNotificationHandler` |
| `eflow-web` | `GET http://localhost:9990` | WildFly management interface (`eflow-web`) |
| `eflow-worker` | `GET http://localhost:8082/health` | Worker health JSON (`{"status":"UP","service":"eflow-worker"}`) |
| `eflow-worker` | `GET http://localhost:9991` | WildFly management interface (`eflow-worker`) |
| `downstream-sim` | `POST http://localhost:8090/oms/services` | SOAP 1.1 RPC endpoint (`validateAddress`, `checkCredit`, `status` / `reportStatus`) |
| `downstream-sim` | `GET http://localhost:8090/health` | Downstream simulator health JSON (`{"status":"UP"}`) |
| `temporal` | `localhost:7233` (gRPC) | Temporal Server (`default` namespace, task queues `address` & `notification`) |
| `temporal-ui` | `http://localhost:8080` | Temporal Web UI (inspect `WF-01-*` & `WF-02-*` runs) |
| `artemis` | `http://localhost:8161` / `tcp://localhost:61616` | Artemis Web Console (`artemis` / `.env` password) & JMS Core/AMQP broker (`jms.WebOrderQueue`, `jms.OrderQueue`, `jms.NotificationQueue`, `DLQ`, etc.) |
| `postgres` | `jdbc:postgresql://localhost:5433/eflow` | PostgreSQL 15 (`eflow_user`; `postgres:5432` inside Docker network) |

### 3.5 Artemis Queues & Downstream SOAP Contracts (Section 9)

Contract queue names and XML payloads (JAXB matching legacy Castor) must remain unchanged:
- **Queues:** `Order intake` (`jms.OrderQueue`), `Order callback` (`jms.OrderCallbackQueue`), `Notification` (`jms.NotificationQueue`), `Credit result` (`jms.CreditResultQueue`), `Network/Billing/CRM request queues`, `Provisioning reply` (`jms.ProvisioningReplyQueue`), `Provisioning callback` (`jms.ProvisioningCallbackQueue`), `Worklist event` (`jms.WorklistEventQueue`), `Cancel order` (`jms.CancelOrderQueue`), `Deprovision` (`jms.DeprovisionQueue`), `Alert` (`jms.AlertQueue`), `VOIP task completed`, and `Dead-letter address`.
- **SOAP Services (`downstream-sim:8090`):** Address validation, Credit check, and Status service (replacing TIBCO RV).

---

## 4. Migration Lifecycle Phases & 4-Week Schedule

### 4.1 Per-Track Lifecycle Phases (Section 11)

Every track and workflow goes through **Phases A–G** using `CLAUDE.md` rules (plan first, evidence over assertion, independent review, no client secrets/names, golden master wins):

| Phase | Outputs | Your Verification / Ownership |
|---|---|---|
| **A. Understand** | Node census, dependency map, debt list, tier & risk per workflow (citing file:line) | Spot-check 10 rows against legacy source; list unknowns |
| **B. Plan** | Migration order, Temporal pattern per workflow, risks, effort (no code yet) | Challenge plan; record decisions as **ADRs** (incl. Appendix A conflicts) |
| **C. Platform** | Maven build, Corretto 8, CXF, JAXB, AES-GCM, Artemis addresses, PostgreSQL init | Contract tests proving WSDL, queue names, XML schemas, and headers unchanged |
| **D. Extract & Translate** | Handlers + DAOs + listeners in `eflow-web`; Workflows + thin Activities in `eflow-temporal-worker` | Run Reviewer Checklist (Sec 11.3): determinism, idempotency, timeouts, no logic in activities, ack/commit after durable effect |
| **E. Prove** | Scenario unit/workflow tests, time-skipping timer tests, Replay CI tests, failure/kill injection, Golden-master diff | Review test outputs; decide & log any accepted golden differences |
| **F. Cut Over** | Cutover runbook (`WF-06`, `WF-07`), 50-instance rehearsal, rollback procedure | Own cutover choice and rollback validation |
| **G. Hand Over** | Translation notes (node-to-construct table per workflow), ADRs, demo, `claude-ledger.md` | Peer-reviewed; ensure another teammate can operate from docs |

### 4.2 Delivery Schedule & Gates (Section 12)

| Week | Track | Scope | Exit Gate |
|---|---|---|---|
| **0 (2 days)** | Setup | Legacy package runs & reproduces goldens (done); target Compose up; Temporal hello-world; `CLAUDE.md` in both target repos | Golden files regenerate identically |
| **1** | Simple | Full Phase A census & plan; `S-A` (`WF-01`), `S-B` (`WF-02`), `S-C` (foundation), `S-D` (WLS intake) | Reviewed census & plan; Simple scenarios match golden |
| **2** | Medium | `M-A` (`WF-03`), `M-B` (`WF-04`), `M-C` (`WF-09` + versioning drill + TIBCO→SOAP + Kafka 3.x) | ADR reviewed; kill-consumer & kill-worker tests pass; TIBCO/Kafka replacements pass |
| **3** | Complex (1) | `C-A` (`WF-05`), `C-B` (`WF-06`), `C-D` (`WF-08` sweeper) | Race tests (early/late/duplicate signals) & versioning evidence pass |
| **4** | Complex (2) | `C-C` (`WF-07` + zero-touch bridge), cutover rehearsal (50 instances), 6 integrated validation checks, demo | All 6 validation checks pass; runbook peer-reviewed |

---

## 5. Complete Deliverables Checklist (Section 15 & Section 5.4)

### 5.1 Mandatory Deliverables (15 Items)

- [x] **D1. Repositories & Docs:** `eflow-web`, `eflow-temporal-worker`, and `migration-docs/`, each with `README.md` setup instructions and `CLAUDE.md`.
- [ ] **D2. Full-Stack Docker Compose:** Single Compose file in `eflow-web` starting `postgres`, `artemis`, `temporal`, `temporal-ui`, `kafka`, `eflow-web`, `eflow-worker`, `downstream-sim` (and `legacy-broker` for Complex) with health checks and zero manual steps. *(Simple stack up; `kafka` & `legacy-broker` pending Medium/Complex.)*
- [ ] **D3. Handler Layer (`eflow-web`):** Dedicated Handler per workflow step for all DB writes, decisions, SOAP calls, and Artemis publishes; zero DB/JMS/business logic in worker activities. *(Simple-tier handlers complete; Medium/Complex handlers pending.)*
- [ ] **D4. Activity REST Controllers (`eflow-web`):** REST endpoints dispatching worker activity calls to matching Handlers. *(Simple-tier endpoints complete.)*
- [x] **D5. Simple Workflows (`WF-01`, `WF-02`, `S-C`, `S-D`):** All Simple golden scenarios match; platform libraries migrated; contracts preserved.
- [ ] **D6. Medium Workflows (`WF-03`, `WF-04`, `WF-09`):** Retries, LIFO Saga, signals, freeze/unfreeze, extended VOIP spec, and versioning drill verified end-to-end.
- [ ] **D7. Complex Workflows (`WF-05`, `WF-06`, `WF-07`, `WF-08`):** 2-of-3 quorum, chained human-task timers, 4 child workflows + Saga + cancel-anywhere, and visibility-based sweeper Schedule.
- [ ] **D8. TIBCO RV Replacement & Kafka 3.x Rewrite:** Reviewed ADR; zero lost status events when status service is down; consumer-kill test passes with no lost records and idempotent handling.
- [ ] **D9. Zero-Touch Bridge (Complex):** ActiveMQ Classic ↔ Artemis bridge preserving `JMSCorrelationID`, `JMSReplyTo`, `JMSType`, `JMSPriority`, and custom headers bidirectionally.
- [ ] **D10. Web UI (Vanilla HTML/CSS/JS):** All 7 pages in Section 3.1 load, validate on server & client, drive workflows via Java controllers, and show live state + DB history. *(Simple `/eflow/orders/new` and `/eflow/orders/status/{id}` complete.)*
- [x] **D11. Messaging & Notification Log:** Every handler notification (sent and failed) recorded in `notification_log`; DB-first, publish-second rule enforced.
- [x] **D12. Secrets & Config Externalisation:** Zero hard-coded secrets; AES-GCM key, DB/broker passwords from env vars or uncommitted `.env`; never logged or passed in workflow input.
- [x] **D13. Schema on First Run:** Empty PostgreSQL volume creates all 13 application tables (`orders`, `order_history`, `order_line_items`, `address_validation`, `inventory`, `reservations`, `approval_tasks`, `provisioning_status`, `alerts`, `notification_log`, `voip_process`, `voip_task`, `voip_process_attribute`) plus Temporal schema.
- [ ] **D14. Verification & Golden-Master Report:** Unit tests (handlers), in-process Temporal workflow tests (all 45 scenarios, time-skipping timers, signals, Saga, cancel), CI **Replay tests** (every workflow with timer/signal/child), and Golden-master diff report (every diff fixed or justified).
- [ ] **D15. Documentation, Cutover & Ledger:** Peer-reviewed ADRs (all 5 Appendix A conflicts), node-to-construct translation notes, cutover runbook + 50-instance rehearsal, and honest `claude-ledger.md` (recording mistakes caught & fixed).

### 5.2 Integrated Validation Checks (Section 5.4 — Must All Pass on WildFly + Artemis + Worker)

- [ ] **V1.** In-VM messaging parity
- [ ] **V2.** Zero-touch bridge header transparency (both directions)
- [ ] **V3.** Full workflow lifecycle end-to-end
- [ ] **V4.** Async callback and correlation via signals
- [ ] **V5.** Worker JVM kill and transparent Temporal resume
- [ ] **V6.** Saga compensation after an injected downstream error
- [ ] **ADR:** Defend worker hosting inside WildFly (`eflow-worker`) vs standalone process

### 5.3 Stretch Goals (Optional, Section 15.2)

- [ ] **S1.** Dashboard query counting active workflows by type via Temporal execution listing
- [ ] **S2.** Search attributes (`orderNumber`) indexed for Temporal UI search
- [ ] **S3.** Payload encryption via custom Temporal `DataConverter` (+ cost note)
- [ ] **S4.** WSDL-generated contract tests replacing the hand-built scenario switch
- [ ] **S5.** Semi-automated JPD-to-Temporal skeleton generator piloted on Simple tier

---

## 6. Grading Breakdown (Pass = 70% + All 3 Tracks Complete)

| Criterion | Weight |
|---|---|
| Behavioural parity with golden masters | 25% |
| Correct Temporal and messaging design (including Handler rule) | 25% |
| Verification discipline (failure injection, replay, contract tests, shown evidence) | 15% |
| Use of Claude (setup, plan-first, review, honest ledger) | 15% |
| Assessment, planning, and cutover documents | 10% |
| Live explanation (demo Q&A) | 5% |
| Documentation and handover | 5% |
