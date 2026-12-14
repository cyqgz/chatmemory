# AGENTS.md

Spring Boot 4 / Spring AI playground for **Spring AI session memory**: persisting conversation history in Postgres via `spring-ai-starter-model-session-jdbc`, compacting old turns, and recalling compacted content via tools. Three sibling controllers expose the variants.

Repository: `sessionmemory` (GitHub `cyqgz/sessionmemory`).

## Stack

- Java **21**, Spring Boot **4.2.0**, Spring AI **2.1.0** (BOM-managed).
- Chat model: **Ollama** (`ministral-3` by default). Must be running at `OLLAMA_BASE_URL` (default `http://localhost:11434`) with the model pulled.
- Session store: **JDBC on Postgres**, schema auto-created (`spring.ai.session.repository.jdbc.initialize-schema: always`).
- Postgres comes from `compose.yaml`; Spring Boot dev services starts/stops it automatically with the app (a running stack from `docker compose up -d` also works).

## Commands

```bash
./mvnw spring-boot:run          # start app; auto-starts the postgres compose service
./mvnw test                     # FAILS: docker-compose is skipped in tests by default
./mvnw test -Dspring.docker.compose.skip.in-tests=false   # correct way to run tests
./mvnw -Dtest=MemoryApplicationTests#contextLoads test -Dspring.docker.compose.skip.in-tests=false
```

- No lint/format/typecheck tooling; Maven is the only build entrypoint.
- Tests need Docker running: without a datasource URL the context fails with `Failed to determine a suitable driver class`.
- Smoke-test HTTP calls live in `requests.http` (VS Code REST Client style).

## Gotchas

- **Boot 4 starter names**: use `spring-boot-starter-webmvc` / `spring-boot-starter-webmvc-test`. The Boot 3 names (`-web`, `-starter-test`) do not apply here.
- **Session IDs are per-request**: each controller builds its own `ChatClient` with `.defaultAdvisors(...)`, then attaches the conversation with `.advisors(SessionAdvisors.session(sessionId))` on every prompt. Don't move session state into a field or singleton.
- **Recall requires `sessionIdInToolContext(true)`**: `SessionRecallTools` reads the session id from the tool context; without it, search cannot see the conversation.
- **Compaction is configured per controller**: `/compact` keeps the last 3 turns, `/recall` keeps the last 2; both trigger after 3 turns (`TurnCountTrigger(3)`).
- An in-memory repository alternative (`InMemorySessionRepository`) is commented out in `MemoryApplication.java`; the JDBC repository is active.
- `.github/modernize/` is generated VS Code Java-upgrade/telemetry tooling, not project CI. Leave it alone.

## Git workflow

- Commit and push to `origin/main` after finishing changes; permission is pre-approved, no need to ask.
- Use descriptive commit messages and verify the push landed (`git status --short --branch`).

## Layout

- `src/main/java/dev/mike/memory/`
  - `MemoryApplication` – app entry point
  - `controller/`
    - `ChatController` – plain persisted session (`/chat/{sessionId}`)
    - `CompactionController` – session + turn-based compaction (`/compact/{sessionId}`)
    - `RecallController` – compaction + system prompt + `SessionRecallTools` (`/recall/{sessionId}`)
- `src/main/resources/application.yaml` – Ollama URL/model and JDBC session schema settings.
- `compose.yaml` – Postgres (`chatmemory` / `chatuser` / `password`, host port 5532; the database identifiers predate the repo rename).
