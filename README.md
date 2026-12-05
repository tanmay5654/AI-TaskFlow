# AI TaskFlow

AI TaskFlow is a modular-monolith portfolio project for tasks and reviewable email-derived suggestions. The runnable demo uses labeled sample emails and deterministic suggestions; it does not connect to a real mailbox.

## Architecture

~~~mermaid
flowchart LR
  UI[React + TypeScript] -->|HTTP session API| API[Spring Boot REST API]
  API --> DB[(PostgreSQL)]
  API --> DEMO[Demo sample provider]
  API --> GMAIL[Gmail API]
  API --> AI[OpenAI extraction provider]
  DB --- MIG[Flyway migrations]
~~~

## Run the demo

Requirements: Docker with Compose.

    cp .env.example .env
    docker compose up --build

Open http://localhost:5173. The backend is published on port 8081 by default (override with BACKEND_PORT). The first sign-in using demo@taskflow.local / taskflow123 registers the demo user. Create tasks, use Sync inbox, then review and approve or dismiss suggestions. The interface labels the sample provider. Stop with docker compose down; docker compose down -v also deletes local database data.

For local development, run PostgreSQL on port 5432, then run mvn spring-boot:run from the repository root. Run npm install and npm run dev from frontend.

## Technology and structure

- Java 21, Spring Boot 3.5, Spring Security password hashing and HTTP sessions
- PostgreSQL, Flyway migrations, Hibernate schema validation
- React, TypeScript and Vite
- backend/src/main/java/com/taskflow/api contains REST endpoints and session identity checks
- backend/src/main/resources/db/migration contains the database schema
- frontend/src contains the dashboard

## API

All endpoints use /api/v1. Authentication: GET /auth/csrf, POST /auth/register, POST /auth/login, POST /auth/logout, GET /auth/me. Tasks: GET and POST /tasks, GET/PATCH/DELETE /tasks/{id}. Suggestions: GET /suggestions, PATCH /suggestions/{id}, POST /suggestions/{id}/approve, POST /suggestions/{id}/reject. Gmail: GET /integrations/gmail/status, GET /integrations/gmail/connect, GET /integrations/gmail/callback, POST /integrations/gmail/sync, DELETE /integrations/gmail/disconnect. Swagger UI is at /swagger-ui.html and health is at /actuator/health.

## Configuration and security

See .env.example. Passwords are BCrypt-hashed. The browser receives an HTTP-only session cookie; task and suggestion database operations scope by session user ID. Credentialed CORS is restricted to the configured frontend origin.

The API uses CSRF tokens for browser mutations, BCrypt passwords, session ID rotation after login, HTTP-only session cookies, restricted credentialed CORS and per-IP/per-user request limits. For HTTPS deployment, set COOKIE_SECURE=true and serve the frontend/API through one origin or a same-site reverse proxy. Manage all credentials in a deployment secret store.

The schema stores suggestion text and processed-message IDs. The sample provider uses fixed message IDs. Do not put real email data into demo mode.

## Gmail and OpenAI live mode

Live mode is enabled with DEMO_MODE=false. Configure these values in .env:

- GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET from a Google Cloud OAuth Web application.
- GOOGLE_REDIRECT_URI, exactly matching the authorized redirect URI in Google Cloud. With the default Compose host port this is http://localhost:8081/api/v1/integrations/gmail/callback.
- TOKEN_ENCRYPTION_KEY as a base64-encoded 32-byte key. Generate one with openssl rand -base64 32. Keep it stable and private; changing it makes stored tokens unreadable.
- OPENAI_API_KEY and optionally OPENAI_MODEL (default gpt-4o-mini).
- Set DEMO_MODE=false and restart with docker compose up --build.

In Google Cloud, enable the Gmail API, configure the OAuth consent screen, add your account as a test user while the app is in testing, create a Web application OAuth client, and add the redirect URI above. TaskFlow requests gmail.readonly plus userinfo.email to display the connected account. Sign in to TaskFlow, open Integrations, and choose Connect Gmail. OAuth state is checked against the session. Access and refresh tokens are encrypted at rest; neither is returned to the browser or written to logs.

Live sync reads message subject and text body only, skips attachments, limits text sent to the model, records IDs for idempotency, and stores actionable suggestions for human review. Sync can be started manually or runs on a 24-hour schedule. Disconnect attempts token revocation, removes token and email metadata rows, clears source message IDs from approved tasks, and retains the approved tasks.

The AI sends the subject and bounded body text to the configured OpenAI model using JSON mode. It treats email as untrusted input, validates output, ignores invalid dates and retries transient failures at most twice. Live OAuth and AI calls require valid user credentials and have not been tested against external accounts in this environment.

## Testing and known limitations

Run backend tests with mvn test using Java 21 and frontend checks with cd frontend && npm run build && npm test. The Docker backend build runs the Maven test phase. Backend tests cover token encryption, extraction (empty/multiple/invalid output and rate-limit retry), rate limits, PostgreSQL migrations, task ownership, duplicate flagging, sync idempotency and one-time suggestion approval. Testcontainers tests skip when Docker is unavailable; the CI runner supplies Docker. Frontend tests cover sign-in and the task/suggestion flow.

The dashboard includes task search/status filtering/sorting, inline status changes, a Kanban board, task create/edit/delete, and AI suggestion editing/approval/rejection. The API currently returns unpaginated task and suggestion lists. Rate limits are process-local, and large-mailbox backfill controls and provider failure observability need production hardening.

## Folder structure

- backend/src/main/java: Spring Boot API, security, integration providers and scheduler
- backend/src/main/resources/db/migration: versioned PostgreSQL migrations
- backend/src/test/java: backend unit tests and PostgreSQL Testcontainers migration check
- frontend/src: React dashboard, styles and UI tests
- docker-compose.yml and Dockerfiles: local stack
- .github/workflows/ci.yml: Java and frontend CI
- INTERVIEW_NOTES.md: design choices and trade-offs

## Future improvements

Add task and suggestion pagination, durable distributed rate limits, Gmail OAuth callback/refresh mocks, concurrent sync tests, safe historical-mail backfill, production metrics and accessible keyboard review controls.
