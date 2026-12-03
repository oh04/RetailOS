# RetailOS

Store operations prototype for inventory, tasks, scheduling, and attendance.

- **Inventory:** product catalog, stock adjustments and history, CSV import and export, and expiration alerts.
- **Operations:** task assignments, overdue work, and backroom workflows.
- **Workforce:** weekly scheduling, availability and time-off requests, coverage, and attendance review.
- **Access:** employee and manager workflows, session-based sign-in, and audit events.

A React and TypeScript client calls a Java 21 Spring Boot API. PostgreSQL stores data and Flyway manages migrations. Backend integration tests use Testcontainers. The client uses Vitest.

## Run locally

Install Java 21, Docker with Compose, and Node.js 24. From the repository root:

```bash
cp .env.example .env
# Set a local POSTGRES_PASSWORD in .env first.
docker compose up -d --wait
set -a
. ./.env
set +a
cd backend
bash ./mvnw spring-boot:run
```

In a second terminal, from the repository root:

```bash
cd frontend
npm ci
npm run dev
```

Open the URL printed by Vite. The client proxies API requests to port 8080. To set up a manager on a fresh database, provide `BOOTSTRAP_MANAGER_ENABLED=true`, `BOOTSTRAP_MANAGER_EMAIL`, and `BOOTSTRAP_MANAGER_PASSWORD` in the local backend environment before starting it.

## Tests

With Docker running, use `bash ./mvnw verify` in `backend/`. In `frontend/`, run `npm ci`, then `npm test` and `npm run build`.
