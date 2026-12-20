# eflow-temporal-worker

Target workflow & thin-activity worker (migrated WLI JPD tier) deployed on WildFly 26.1 / Amazon Corretto 8.

## Build & Test (via Docker / Maven on Corretto 8)
```sh
docker run --rm -v "$PWD":/app -w /app maven:3.9-amazoncorretto-8 mvn test
```

## Task Queues (Simple Tier)
- `address` — `AddressValidationWorkflow` (`WF-01`)
- `notification` — `OrderNotificationWorkflow` (`WF-02`)

## Health Endpoint (Docker Compose)
- `GET http://localhost:8082/health`
