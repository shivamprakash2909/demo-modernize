# Phase A — Legacy Assessment, Node Census & Debt Map (Simple Tier)

> Legacy source paths remain **read-only**. Every claim below cites the exact legacy file and line verified during Phase A.

## 1. Simple-Tier Component & Node Census

| Track | Legacy File | Nodes / Entrypoints | Legacy Behaviour | External Dependencies |
|---|---|---|---|---|
| **S-A: WF-01 AddressValidation** | `eflow-legacy-wli/src/com/lumenpoc/oms/jpd/Wf01AddressValidation.java` | **12 nodes:** `Start`, `ExtractAddress` (`TRANSFORM`), `ValidateAddressSOAP` (`CONTROL_SEND_RECEIVE`), `CheckResult` (`DECISION`), `SaveValid` (`PERFORM`), `SaveInvalid` (`PERFORM`), `ReplyToClient` (`CALLBACK`), `Route` (`DECISION`), `EndValid`, `EndInvalid`, `SoapFailure` (`EXCEPTION_HANDLER`), `EndUnavailable` | Unmarshals `<order>` XML (`OrderCodec` L27-33), calls SOAP `validateAddress` (`AddressValidationClient.java:5-8`, 500 ms timeout, **0 retries**), saves `VALID`/`INVALID` via H2 `MERGE INTO ADDRESS_VALIDATION` (`Wf01AddressValidation.java:78-82`), builds `<addressValidationReply>`, ends `COMPLETED/VALID`, `COMPLETED/INVALID_ADDRESS`, or `FAILED/VALIDATION_UNAVAILABLE`. | SOAP `validateAddress` (`SoapSimServer.java:50-56`), H2 `ADDRESS_VALIDATION`. |
| **S-B: WF-02 OrderNotification** | `eflow-legacy-wli/src/com/lumenpoc/oms/jpd/Wf02OrderNotification.java` | **6 nodes:** `Start`, `BuildNotification` (`TRANSFORM`), `PublishNotification` (`CONTROL_SEND`), `EndNotified` (`END`), `PublishFailure` (`EXCEPTION_HANDLER`), `EndNotSent` (`END`) | Unmarshals `<order>` XML, builds `<notification order-id="...">` XML (`OrderCodec.toXml`, L27-36), sends to `Queues.NOTIFICATION` (`jms.NotificationQueue`, L47) with props `source=WF-02`, `scenario`, `JMSCorrelationID`. On exception (`JmsControl.FaultInjector` or broker error), catches via `PublishFailure` → `FAILED/NOTIFICATION_NOT_SENT`. | ActiveMQ `jms.NotificationQueue`. |
| **S-C: Platform Foundation** | `Order.java`, `OrderCodec.java`, `castor-mapping.xml`, `AxisClientSupport.java`, `DesCredentialUtil.java`, `Queues.java`, `OmsDatabase.java`, `WlsDatabase.java`, `conf/log4j.xml`, `conf/credentials.properties` | Shared foundation | Java 6 syntax compiled via Ant; Castor 1.3.3 static `Mapping` (`OrderCodec.java:11`); Axis 1.4 RPC/encoded `Service`/`Call` per request (`AxisClientSupport.java:33-42`, 500 ms timeout, plaintext creds); `double amount` (`Order.java:10`); DES/ECB with hard-coded key `"L3gacyK1"` (`DesCredentialUtil.java:13`); compile-time queue constants (`Queues.java:6-19`); Log4j 1.2.17; H2 DDL in Java code. | H2, Axis 1.4, Castor 1.3.3, ActiveMQ 5.15, Log4j 1.2. |
| **S-D: WLS Order Intake** | `eflow-legacy-wls/src/com/lumenpoc/wls/ejb/OrderIntakeMdb.java`, `OrderServiceBean.java`, `OrderXml.java`, `Jndi.java`, `WlsDatabase.java` | `OrderIntakeMdb.onMessage` (`jms.WebOrderQueue`) → `OrderServiceLocal` (`java:comp/env/ejb/OrderService`) → `JmsGateway` (`jms.OrderQueue`) → `RvBus` | Parses `<webOrder id="..." customer="..." amount="..." ship="street|city|postcode"><item .../></webOrder>` (`OrderIntakeMdb.java:32-38`), inserts into `WLS_INTAKE` (`OrderServiceBean.java:19-28`), hand-builds `<order>` XML (`OrderXml.java:11-24`), forwards to `jms.OrderQueue` with `JMSCorrelationID=orderId`, publishes RV `LUMEN.ORDER.RECEIVED.<customer>`, **swallows all exceptions and acks** (`OrderIntakeMdb.java:46-50`). | ActiveMQ `jms.WebOrderQueue` & `jms.OrderQueue`, H2 `WLS_INTAKE`, `RvBus`. |

## 2. Simple-Tier Golden Master Contract

### WLI Simple Scenarios (6 of 39)
1. `WF-01 HAPPY` → `COMPLETED` / `VALID` (`ADDRESS_VALIDATION.STATUS = VALID`)
2. `WF-01 REJECT` → `COMPLETED` / `INVALID_ADDRESS` (`ADDRESS_VALIDATION.STATUS = INVALID`)
3. `WF-01 DOWNSTREAM_FAIL` → `FAILED` / `VALIDATION_UNAVAILABLE` (no `ADDRESS_VALIDATION` row)
4. `WF-01 TIMEOUT` → `FAILED` / `VALIDATION_UNAVAILABLE` (no `ADDRESS_VALIDATION` row)
5. `WF-02 HAPPY` → `COMPLETED` / `NOTIFIED` (`jms.NotificationQueue` receives `<notification order-id="...">`)
6. `WF-02 DOWNSTREAM_FAIL` → `FAILED` / `NOTIFICATION_NOT_SENT`

### WLS Intake Scenarios (3 of 6)
1. `WLS-INTAKE_HAPPY` → 1 row in intake table, `<order id="WEB-1">` forwarded with correlation ID `WEB-1`, 0 failures
2. `WLS-INTAKE_DUPLICATE` → Legacy swallowed duplicate `WEB-2`; Target explicitly rejects duplicate while workflow is running (`workflowId = orderId`)
3. `WLS-INTAKE_POISON` → Legacy acked & dropped malformed XML; Target routes unparseable payload to Artemis DLQ (`DLQ`) after bounded redelivery

## 3. Legacy Debt Register Mapping (Simple Tier)

| Legacy ID / Location | Debt | Target Remedy |
|---|---|---|
| `Wf01AddressValidation.java:78` | Inline `MERGE` SQL in JPD, no SOAP/DB separation | `ValidateAddressHandler` (SOAP) + `SaveAddressValidationHandler` (`@Transactional` PostgreSQL upsert) |
| `Wf02OrderNotification.java:47` | Hard-coded `Queues.NOTIFICATION` | Externalised Artemis address (`eflow.queues.notification`) |
| `Order.java:10` | `double amount` | `java.math.BigDecimal` |
| `OrderCodec.java:9-11` | Castor + static mutable `Mapping` | JAXB-annotated DTOs + thread-safe `JAXBContext` singleton |
| `AxisClientSupport.java:14,22,33` | Axis 1.4 EOL, new `Call` per invoke, plaintext creds | Apache CXF 3.5.x client + env/secret-sourced credentials + HTTPConduit timeouts |
| `DesCredentialUtil.java:10-20` | DES/ECB + hard-coded key `"L3gacyK1"` | AES-256-GCM (`AES/GCM/NoPadding`) with random 12-byte IV, key from env var `EFLOW_CRYPTO_KEY` |
| `conf/log4j.xml:3` | Log4j 1.x (CVE-2019-17571) | Log4j2 (`2.23.1`) |
| `W-01` / `OrderIntakeMdb.java:46` | Swallow-and-ack on duplicate/malformed | Reject running duplicate; bounded redelivery → Artemis `DLQ` |
| `W-02` / `OrderIntakeMdb.java:41-44` | DB write + JMS/workflow start not atomic | Write intake row first, start workflow / publish second |
| `W-03` / `OrderIntakeMdb.java` | No idempotency key | `workflowId = orderId`; DB unique primary key |
| `W-04` / `Jndi.java` | Global string JNDI lookups | Spring `@Service` / constructor injection |
| `W-06` / `OrderXml.java` | Hand-built XML string | Shared JAXB DTOs (`OrderXmlPayload` / `OrderDocument`) |
| `W-11`, `W-12` / `WlsDatabase.java` | Unpooled JDBC, hard-coded URL, DES | HikariCP / WildFly DataSource + PostgreSQL env config |
