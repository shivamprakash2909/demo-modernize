# Simple Tier End-to-End Verification Runbook (`WF-01`, `WF-02`, `S-D`) — PowerShell

Reproducible step-by-step **Windows PowerShell** guide to build the deployable archives (`.war`), reset and start the full Docker Compose stack from scratch, inspect the deployed files inside WildFly, trace **Workflow 1 (`WF-01` AddressValidation)** and **Workflow 2 (`WF-02` OrderNotification)** end-to-end, and inspect logs across every tier.

> **Archive format note:** [eflow-web-war/pom.xml](eflow-web/eflow-web-war/pom.xml) and [eflow-worker-war/pom.xml](eflow-temporal-worker/eflow-worker-war/pom.xml) package deployable **`.war`** archives (`eflow-web.war` and `eflow-worker.war`), deployed directly into WildFly 26.1 (`/opt/wildfly/standalone/deployments/`).

---

## 1. Prerequisites Check (PowerShell)

Run all commands from the repository root (`eflow-legacy-package`):

```powershell
# 1. Confirm Docker Desktop engine is running and has >= 6 GiB memory allocated
docker info | Select-String "Server Version|Total Memory|Default Runtime"

# 2. Ensure .env exists (not committed)
if (-not (Test-Path eflow-web\docker\.env)) {
    Copy-Item eflow-web\docker\.env.example eflow-web\docker\.env
}
```

> **Note:** If `Total Memory` is under `4 GiB` (e.g., `1.917GiB`), increase Docker Desktop memory to **6–8 GB** (Docker Desktop → Settings → Resources, or `%UserProfile%\.wslconfig` → `memory=6GB` + `wsl --shutdown`) before starting the 7-container stack.

---

## 2. Clean Build, Unit Tests, Temporal & Replay Tests (From Scratch)

Compile and test both repositories on **Amazon Corretto 8 / Java 8** inside Maven containers (`--mount` safely handles spaces in Windows folder paths):

```powershell
# 1. Build & test eflow-web (unit, AES-GCM, JAXB/Castor codec, CXF SOAP, Handlers, Intake listener)
docker run --rm -v eflow_m2:/root/.m2 `
  --mount "type=bind,source=$($PWD.Path)\eflow-web,target=/app" `
  -w /app maven:3.9-amazoncorretto-8 mvn clean package

# 2. Build & test eflow-temporal-worker (Temporal TestWorkflowEnvironment + WorkflowReplayer tests)
docker run --rm -v eflow_m2:/root/.m2 `
  --mount "type=bind,source=$($PWD.Path)\eflow-temporal-worker,target=/app" `
  -w /app maven:3.9-amazoncorretto-8 mvn clean package
```

### Inspect the built `.war` archives and contents

```powershell
Get-Item eflow-web\eflow-web-war\target\eflow-web.war, eflow-temporal-worker\eflow-worker-war\target\eflow-worker.war |
  Format-Table Name, Length, LastWriteTime

# Optional: inspect classes/libs packaged inside the WARs (uses JDK inside container)
docker run --rm --mount "type=bind,source=$($PWD.Path)\eflow-web\eflow-web-war\target,target=/t" `
  -w /t maven:3.9-amazoncorretto-8 jar tf eflow-web.war | Select-Object -First 40

docker run --rm --mount "type=bind,source=$($PWD.Path)\eflow-temporal-worker\eflow-worker-war\target,target=/t" `
  -w /t maven:3.9-amazoncorretto-8 jar tf eflow-worker.war | Select-Object -First 40
```

Expected:
- `eflow-web`: `8/8` tests pass, `BUILD SUCCESS`, produces `eflow-web\eflow-web-war\target\eflow-web.war`
- `eflow-temporal-worker`: `5/5` tests pass (including `WorkflowReplayer`), `BUILD SUCCESS`, produces `eflow-temporal-worker\eflow-worker-war\target\eflow-worker.war`

---

## 3. Clean Start of the Full Docker Compose Stack

Wipe the database volume (`-v`) so `01-init.sql` creates a fresh PostgreSQL schema on first boot, rebuild the container images, and start all 7 services:

```powershell
docker compose -f eflow-web/docker/docker-compose.yml down -v
docker compose -f eflow-web/docker/docker-compose.yml up --build -d
docker compose -f eflow-web/docker/docker-compose.yml ps
```

Wait until `postgres`, `artemis`, `temporal`, `downstream-sim`, `eflow-web`, and `eflow-worker` show `(healthy)` (~20–30s after containers start), then verify health endpoints:

```powershell
Invoke-RestMethod http://localhost:8081/eflow/health
Invoke-RestMethod http://localhost:8082/health
Invoke-RestMethod http://localhost:8090/health
```

---

## 4. Inspect the Deployed Archives & WildFly Config Inside the Containers

```powershell
# Deployed eflow-web.war + .deployed marker
docker compose -f eflow-web/docker/docker-compose.yml exec eflow-web `
  ls -lh /opt/wildfly/standalone/deployments/

# Custom WildFly server config (PostgreSQL EflowDS + Artemis RA)
docker compose -f eflow-web/docker/docker-compose.yml exec eflow-web `
  ls -lh /opt/wildfly/standalone/configuration/standalone-eflow.xml

# Deployed eflow-worker.war + .deployed marker
docker compose -f eflow-web/docker/docker-compose.yml exec eflow-worker `
  ls -lh /opt/wildfly/standalone/deployments/
```

Expected:
- `eflow-web.war` + `eflow-web.war.deployed`
- `eflow-worker.war` + `eflow-worker.war.deployed`

---

## 5. Tail Live Logs While Running Workflow 1 (`WF-01`)

Open a **second PowerShell window** in the repository root and stream logs across `eflow-web`, `eflow-worker`, and `downstream-sim`:

```powershell
docker compose -f eflow-web/docker/docker-compose.yml logs -f --tail=20 eflow-web eflow-worker downstream-sim
```

In your **first PowerShell window**, trigger all 4 `WF-01` scenarios + duplicate check using `curl.exe` (use `curl.exe`, not `curl`, since `curl` in PowerShell is an alias for `Invoke-WebRequest`), or submit via the browser UI at `http://localhost:8081/eflow/orders/new`:

```powershell
# 1) HAPPY -> WF-01 COMPLETED/VALID + triggers WF-02 COMPLETED/NOTIFIED
curl.exe -i -X POST http://localhost:8081/eflow/orders `
  -d "orderNumber=ORD-TRACE-1" -d "customerAccount=CUST-1001" -d "serviceType=FIBER_INTERNET" `
  -d "orderAmount=1200.00" -d "street=1 Main St" -d "city=Springfield" -d "postcode=12345" `
  -d "sku=SKU-ROUTER-100" -d "quantity=1" -d "scenarioSwitch=HAPPY"

# 2) REJECT -> WF-01 COMPLETED/INVALID_ADDRESS (WF-02 not triggered)
curl.exe -i -X POST http://localhost:8081/eflow/orders `
  -d "orderNumber=ORD-TRACE-2" -d "customerAccount=CUST-1001" -d "serviceType=FIBER_INTERNET" `
  -d "orderAmount=1200.00" -d "street=1 Main St" -d "city=Springfield" -d "postcode=12345" `
  -d "sku=SKU-ROUTER-100" -d "quantity=1" -d "scenarioSwitch=REJECT"

# 3) TIMEOUT -> WF-01 FAILED/VALIDATION_UNAVAILABLE (500ms CXF timeout, 0 retries)
curl.exe -i -X POST http://localhost:8081/eflow/orders `
  -d "orderNumber=ORD-TRACE-3" -d "customerAccount=CUST-1001" -d "serviceType=FIBER_INTERNET" `
  -d "orderAmount=1200.00" -d "street=1 Main St" -d "city=Springfield" -d "postcode=12345" `
  -d "sku=SKU-ROUTER-100" -d "quantity=1" -d "scenarioSwitch=TIMEOUT"

# 4) DOWNSTREAM_FAIL -> WF-01 FAILED/VALIDATION_UNAVAILABLE (SOAP 500 fault, 0 retries)
curl.exe -i -X POST http://localhost:8081/eflow/orders `
  -d "orderNumber=ORD-TRACE-4" -d "customerAccount=CUST-1001" -d "serviceType=FIBER_INTERNET" `
  -d "orderAmount=1200.00" -d "street=1 Main St" -d "city=Springfield" -d "postcode=12345" `
  -d "sku=SKU-ROUTER-100" -d "quantity=1" -d "scenarioSwitch=DOWNSTREAM_FAIL"

# 5) DUPLICATE -> rejected with 302 redirect (?error=...)
curl.exe -i -X POST http://localhost:8081/eflow/orders `
  -d "orderNumber=ORD-TRACE-1" -d "customerAccount=CUST-1001" -d "serviceType=FIBER_INTERNET" `
  -d "orderAmount=1200.00" -d "street=1 Main St" -d "city=Springfield" -d "postcode=12345" `
  -d "sku=SKU-ROUTER-100" -d "quantity=1"
```

---

## 6. Trace Every Hop of the Executed Flow

### 6.1 Browser UI & JSON API

- New Order Form: `http://localhost:8081/eflow/orders/new`
- Order Status Page: `http://localhost:8081/eflow/orders/status/ORD-TRACE-1`
- JSON Status API:

```powershell
(Invoke-RestMethod http://localhost:8081/eflow/api/orders/ORD-TRACE-1) | ConvertTo-Json -Depth 10
```

### 6.2 Temporal Event History (CLI & UI)

- Browser UI: `http://localhost:8080` (search for `WF-01-ORD-TRACE-1` and `WF-02-ORD-TRACE-1`)
- CLI event history:

```powershell
docker compose -f eflow-web/docker/docker-compose.yml exec temporal `
  tctl --address temporal:7233 workflow show -w WF-01-ORD-TRACE-1

docker compose -f eflow-web/docker/docker-compose.yml exec temporal `
  tctl --address temporal:7233 workflow show -w WF-02-ORD-TRACE-1
```

### 6.3 PostgreSQL Tables & Rows

```powershell
docker compose -f eflow-web/docker/docker-compose.yml exec postgres `
  psql -U eflow_user -d eflow `
    -c "\dt" `
    -c "SELECT order_number, workflow_id, status, amount FROM orders ORDER BY submitted_at;" `
    -c "SELECT order_number, from_status, to_status, actor FROM order_history ORDER BY history_id;" `
    -c "SELECT order_number, outcome, normalized_address FROM address_validation ORDER BY checked_at;" `
    -c "SELECT notification_id, notification_type, business_id, destination, status FROM notification_log ORDER BY notification_id;"
```

### 6.4 WildFly Raw Server Logs Inside Containers

```powershell
docker compose -f eflow-web/docker/docker-compose.yml exec eflow-web `
  tail -n 100 /opt/wildfly/standalone/log/server.log

docker compose -f eflow-web/docker/docker-compose.yml exec eflow-worker `
  tail -n 100 /opt/wildfly/standalone/log/server.log
```

---

## 7. Verify Artemis JMS Intake (`S-D`) & Poison Message `DLQ`

```powershell
# 1. Valid <webOrder> XML sent to jms.WebOrderQueue -> persisted + WF-01 + WF-02 -> NOTIFIED
docker compose -f eflow-web/docker/docker-compose.yml exec artemis `
  /var/lib/artemis-instance/bin/artemis producer `
  --user artemis --password artemis_dev_pw `
  --destination queue://jms.WebOrderQueue --message-count 1 `
  --message '<webOrder id=\"WEB-TRACE-1\" customer=\"CUST-1001\" amount=\"1200.00\" ship=\"1 Main St|Springfield|12345\"><item sku=\"SKU-ROUTER-100\" qty=\"1\"/></webOrder>'

Start-Sleep -Seconds 2
(Invoke-RestMethod http://localhost:8081/eflow/api/orders/WEB-TRACE-1) | ConvertTo-Json -Depth 10

# 2. Malformed poison XML sent to jms.WebOrderQueue -> redelivered 3x -> routed to DLQ
docker compose -f eflow-web/docker/docker-compose.yml exec artemis `
  /var/lib/artemis-instance/bin/artemis producer `
  --user artemis --password artemis_dev_pw `
  --destination queue://jms.WebOrderQueue --message-count 1 `
  --message '<webOrder id=\"WEB-POISON\" customer='

Start-Sleep -Seconds 3
docker compose -f eflow-web/docker/docker-compose.yml exec artemis `
  /var/lib/artemis-instance/bin/artemis queue stat `
  --user artemis --password artemis_dev_pw --queueName DLQ
```

Expected: `DLQ` shows `MESSAGE_COUNT` = `1`. You can also browse queues in the Artemis console at `http://localhost:8161`.

---

## 8. End-to-End Flow Reference (`WF-01`)

1. `POST /eflow/orders` (or `jms.WebOrderQueue` message) → `OrderUiController` / `OrderIntakeListener` → `RecordOrderReceivedHandler` inserts `orders` (`RECEIVED`) + `order_history`.
2. `TemporalSimpleWorkflowClient` starts `AddressValidationWorkflow` (`WF-01-<orderNumber>`) on Temporal task queue `address`.
3. `eflow-worker` (`AddressValidationWorkflowImpl`) schedules thin activity `validateAddress` (`maximumAttempts = 1`) → `AddressValidationActivitiesImpl` `POST`s JSON to `http://eflow-web:8080/api/activities/address/validate`.
4. `ActivityRestController` → `ValidateAddressHandler` → Apache CXF `AddressValidationSoapClient` calls `http://downstream-sim:8090/oms/services` (`validateAddress`, 500 ms receive timeout).
5. On `VALID` / `INVALID`, `AddressValidationWorkflowImpl` calls thin activity `saveValidation` → `POST /api/activities/address/save` → `SaveAddressValidationHandler` upserts `address_validation` and updates `orders` + `order_history`.
6. On `VALID`, `OrderIntakeListener` starts `OrderNotificationWorkflow` (`WF-02-<orderNumber>`) on task queue `notification` → `PublishOrderNotificationHandler` writes `notification_log`, publishes `<notification>` XML to `jms.NotificationQueue`, and `NotificationAuditListener` logs receipt (`RECEIVED`).

---

## 9. Cleanup

```powershell
# Stop stack (keep DB data)
docker compose -f eflow-web/docker/docker-compose.yml down

# Stop stack and delete DB volume
docker compose -f eflow-web/docker/docker-compose.yml down -v
```
