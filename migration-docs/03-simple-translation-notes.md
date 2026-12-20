# Phase G — Simple Tier Translation Notes (`WF-01`, `WF-02`, `S-C`, `S-D`)

## 1. WF-01 AddressValidation (12 legacy nodes → Temporal Workflow + 2 Handlers)

| Legacy Node (`Wf01AddressValidation.java`) | Type | Target Construct | Target File |
|---|---|---|---|
| `Start` | `START` | `AddressValidationWorkflow.execute(input)` with `workflowId = WF-01-<orderId>` | `eflow-temporal-worker/.../AddressValidationWorkflowImpl.java` |
| `ExtractAddress` | `TRANSFORM` | Castor replaced by JAXB DTOs (`OrderXmlCodec`) + typed map fields | `eflow-web/.../OrderXmlCodec.java` |
| `ValidateAddressSOAP` | `CONTROL_SEND_RECEIVE` | Thin `validateAddress` Activity (`maximumAttempts = 1`, 5 s timeout) → REST `POST /api/activities/address/validate` → `ValidateAddressHandler` → Apache CXF 3.5.x `AddressValidationSoapClient` (500 ms receive timeout) | `ValidateAddressHandler.java`, `AddressValidationSoapClient.java` |
| `CheckResult` | `DECISION` | Plain Java conditional checking `available` and `status` | `AddressValidationWorkflowImpl.java` |
| `SaveValid` / `SaveInvalid` | `PERFORM` | Thin `saveValidation` Activity → REST `POST /api/activities/address/save` → `@Transactional` `SaveAddressValidationHandler` → `AddressValidationDao.upsert` + `OrderDao.updateStatus` | `SaveAddressValidationHandler.java`, `AddressValidationDao.java` |
| `ReplyToClient` | `CALLBACK` | Returned synchronously in workflow result map (`replyXml`) | `SaveAddressValidationHandler.java`, `AddressValidationWorkflowImpl.java` |
| `Route`, `EndValid`, `EndInvalid` | `DECISION` / `END` | Return `{finalStatus: "COMPLETED", outcome: "VALID" \| "INVALID_ADDRESS"}` | `AddressValidationWorkflowImpl.java` |
| `SoapFailure`, `EndUnavailable` | `EXCEPTION_HANDLER` / `END` | Catch SOAP/activity failure (no retry) → return `{finalStatus: "FAILED", outcome: "VALIDATION_UNAVAILABLE"}` | `AddressValidationWorkflowImpl.java` |

## 2. WF-02 OrderNotification (6 legacy nodes → Temporal Workflow + 1 Handler)

| Legacy Node (`Wf02OrderNotification.java`) | Type | Target Construct | Target File |
|---|---|---|---|
| `Start` | `START` | `OrderNotificationWorkflow.execute(input)` with `workflowId = WF-02-<orderId>` | `OrderNotificationWorkflowImpl.java` |
| `BuildNotification` | `TRANSFORM` | JAXB `NotificationDocument` (`<notification order-id="...">`) inside Handler | `PublishOrderNotificationHandler.java`, `NotificationDocument.java` |
| `PublishNotification` | `CONTROL_SEND` | Thin `publishNotification` Activity (`maximumAttempts = 3`, 200 ms × 2.0 backoff) → REST `POST /api/activities/notification/publish` → DB-first `notification_log` insert → `ArtemisJmsPublisher` (`jms.NotificationQueue`) | `PublishOrderNotificationHandler.java`, `ArtemisJmsPublisher.java` |
| `EndNotified` | `END` | Return `{finalStatus: "COMPLETED", outcome: "NOTIFIED"}` | `OrderNotificationWorkflowImpl.java` |
| `PublishFailure`, `EndNotSent` | `EXCEPTION_HANDLER` / `END` | Catch `ActivityFailure` after 3 attempts → return `{finalStatus: "FAILED", outcome: "NOTIFICATION_NOT_SENT"}` | `OrderNotificationWorkflowImpl.java` |

**Notification Kind Decision (Section 6.4):**
- `PublishNotification` in `Wf02OrderNotification.java` is a **purpose-of-workflow notification** (`PublishFailure` → `EndNotSent`). Therefore `PublishOrderNotificationHandler` surfaces broker/send exceptions instead of swallowing them, while still recording every attempt (`PENDING` → `SENT`/`FAILED`) in `notification_log` first.

## 3. S-D WLS Order Intake (`OrderIntakeMdb` → `OrderIntakeListener`)

| Legacy Component | Target Construct | Behaviour Change (Documented) |
|---|---|---|
| `OrderIntakeMdb` (`jms.WebOrderQueue`) | `OrderIntakeListener` (`@JmsListener` on `jms.WebOrderQueue` & `jms.OrderQueue`, transacted session) | **Fixed `W-01`:** Malformed XML throws `IllegalArgumentException` so Artemis redelivers 3 times and moves poison messages to `DLQ` (verified). **Fixed `W-03`:** Duplicate orders are rejected cleanly instead of swallowed. |
| `OrderServiceBean` + `Jndi` | `RecordOrderReceivedHandler` + Spring DI | Removed JNDI string lookups; transactional PostgreSQL insert (`orders`, `order_line_items`, `order_history`) runs before workflow start (**Fixed `W-02`**). |
| `OrderXml` string concat | `OrderXmlCodec.parseIncomingOrder` | Validated DOM + JAXB `OrderDocument` with `BigDecimal` amount. |

## 4. Surprises Encountered During Translation
- **Artemis Java 8 Client Line:** `artemis-jms-client:2.31.2` is compiled for Java 11 (class file 55.0) and fails to compile on Amazon Corretto 8; pinned `artemis-jms-client:2.19.1` (Java 8 compatible) against the `2.31.2` Artemis broker.
- **WildFly 26.1 Subsystems & Spring Proxies:** `standalone-full.xml` auto-initializes JSF (failing with NPE on non-JSF Spring WARs) and pre-registers `java:/JmsXA` as `activemq-ra`; both required explicit configuration in `jboss-deployment-structure.xml` and `configure-eflow.cli`. Also, `@EnableTransactionManagement` needed `proxyTargetClass = true` because Handlers implement `StepHandler`.
- **PostgreSQL `GeneratedKeyHolder`:** Unlike H2, PostgreSQL returns all inserted columns for `Statement.RETURN_GENERATED_KEYS`, breaking Spring's `getKey()` unless `new String[] { "notification_id" }` is passed explicitly.
