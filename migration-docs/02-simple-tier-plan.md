# Phase B — Simple Tier Migration Plan (Approved Design)

## 1. Scope & Execution Order
1. **Scaffold target repositories** (`./eflow-web`, `./eflow-temporal-worker`, `./migration-docs`) with `CLAUDE.md`, `README.md`, Maven multi-module builds (`Java 8` / Amazon Corretto 8, WildFly 26.1).
2. **Infrastructure & Platform (`S-C`):**
   - PostgreSQL 15 init script creating `eflow` + `temporal` databases & isolated users, plus application schema (Section 8 tables).
   - Standalone ActiveMQ Artemis `2.31.2` (`broker.xml`) declaring all Section 9 queues/addresses + `DLQ` with bounded redelivery (`max-delivery-attempts=3`).
   - Temporal Server `1.24` (`auto-setup`) + Temporal UI `2.26`.
   - Lightweight `downstream-sim` container (`:8090`) exposing SOAP `validateAddress`, `checkCredit`, and `status` operations compatible with CXF & legacy `SoapSimServer` scenarios.
   - `eflow-web` (`:8081` HTTP, `:9990` WildFly mgmt) & `eflow-temporal-worker` (`:8082` HTTP health, `:9991` WildFly mgmt) built on **WildFly 26.1.3.Final + Amazon Corretto 8** with custom `standalone-eflow.xml` and Artemis RAR deployment.
3. **Handlers & Web Tier (`eflow-web`):**
   - Shared JAXB models matching Castor XML byte-for-byte on contract tags (`<order id="...">`, `<notification order-id="...">`).
   - `AesGcmCredentialUtil` replacing `DesCredentialUtil`.
   - `AddressValidationSoapClient` using Apache CXF 3.5.x (`HTTPConduit` 500 ms receive timeout matching legacy).
   - Handlers: `ValidateAddressHandler`, `SaveAddressValidationHandler`, `PublishOrderNotificationHandler` (DB-first `notification_log` write → Artemis publish; surfaces failure so `WF-02` returns `NOTIFICATION_NOT_SENT`), plus `RecordOrderReceivedHandler` for intake persistence.
   - Activity REST Controller exposing `/api/activities/address/validate`, `/api/activities/address/save`, `/api/activities/notification/publish`.
   - `OrderIntakeListener` consuming `jms.WebOrderQueue` (and `jms.OrderQueue`): validates/parses `<webOrder>` or `<order>` XML, persists intake + `orders` + `order_history`, starts `WF-01` + `WF-02` via `TemporalWorkflowClient` with `workflowId = orderId`, rejects duplicates while running, and throws on malformed XML so Artemis moves poison messages to `DLQ` after bounded redelivery.
   - Minimal vanilla HTML5/CSS/JS UI: `GET /eflow/orders/new`, `POST /eflow/orders`, `GET /eflow/orders/status/{id}`, `GET /eflow/api/orders/{id}`.
4. **Workflows & Thin Activities (`eflow-temporal-worker`):**
   - `AddressValidationWorkflow` (`WF-01`, task queue `address`):
     - Calls `validateAddress` activity (`maximumAttempts = 1` — **no retry**, preserving legacy behaviour).
     - On valid/invalid: calls `saveValidation` activity, returns `COMPLETED/VALID` or `COMPLETED/INVALID_ADDRESS`.
     - On SOAP fault/timeout: returns `FAILED/VALIDATION_UNAVAILABLE` (business outcome returned cleanly or mapped to match golden).
   - `OrderNotificationWorkflow` (`WF-02`, task queue `notification`):
     - Calls `publishNotification` activity (`maximumAttempts = 3` with short backoff; after exhaustion + DLQ, surfaces failure → `FAILED/NOTIFICATION_NOT_SENT`).
   - Thin activity implementations: strictly 1 synchronous HTTP call each to `eflow-web` REST controller. No DB, no JMS, no business rules.
5. **Prove & Hand Over (Phases E–G):**
   - Handler unit tests, JAXB vs Castor parity test, Temporal `TestWorkflowEnvironment` tests for all 6 WLI Simple + 3 WLS intake scenarios, Temporal Replay tests, full Docker Compose integration verification, golden-master comparison report, Simple-tier translation notes, cutover note, and `claude-ledger.md`.
