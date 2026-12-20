# eflow-web

Target web tier (migrated WLS + Handler layer) deployed on WildFly 26.1 / Amazon Corretto 8.

## Build & Test (via Docker / Maven on Corretto 8)
```sh
docker run --rm -v "$PWD":/app -w /app maven:3.9-amazoncorretto-8 mvn test
```

## Full-Stack Run (Docker Compose)
```sh
cp docker/.env.example docker/.env   # or use defaults in docker-compose.yml
docker compose -f docker/docker-compose.yml up --build -d
```

## Endpoints
- UI: `http://localhost:8081/eflow/orders/new`, `http://localhost:8081/eflow/orders/status/{id}`
- Temporal UI: `http://localhost:8080`
- Artemis Console: `http://localhost:8161`
- Downstream SOAP Sim: `http://localhost:8090/oms/services`
