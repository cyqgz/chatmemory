# sessionmemory

A Spring Boot / Spring AI demo of **session memory**: how to persist chat history in Postgres, keep prompts bounded with compaction, and recover compacted details with a search tool.

The project is built on Spring AI's session memory support (`spring-ai-starter-model-session-jdbc`): the JDBC repository stores sessions and their events, and memory advisors replay, compact, and search that history per request.

Three endpoints use the same persisted-session mechanism but configure memory differently, so you can compare the trade-offs side by side.

| Endpoint | Memory behavior | Why it exists |
| --- | --- | --- |
| `POST /chat/{sessionId}` | Full history replayed on every turn | Baseline: maximum fidelity, prompt grows without bound |
| `POST /compact/{sessionId}` | Compacts after 3 turns, keeps the last 3 verbatim | Bounded prompt, but compacted details may be lost |
| `POST /recall/{sessionId}` | Compacts after 3 turns, keeps the last 2, and adds a search tool | Recovers details that compaction dropped |

`/recall` also injects a system prompt telling the model to call `conversation_search` whenever the user mentions something it can no longer see.

## Stack

- Java 21
- Spring Boot 4.2 (Web MVC, Docker Compose dev services)
- Spring AI 2.1 with the Ollama chat model
- JDBC session repository backed by Postgres

## Prerequisites

- Java 21 (`java -version`)
- Docker (for the Postgres container)
- [Ollama](https://ollama.com) running locally with the default model pulled:

  ```bash
  ollama pull ministral-3
  ```

No separate `docker compose up` is required: Spring Boot's dev services start the `postgres` service from `compose.yaml` when the app starts and stop it on shutdown. Starting it manually also works.

## Run

```bash
./mvnw spring-boot:run
```

The app listens on `http://localhost:8080`. Point it at a different Ollama instance or model with environment variables:

```bash
OLLAMA_BASE_URL=http://localhost:11434 OLLAMA_MODEL=ministral-3 ./mvnw spring-boot:run
```

## Try it

Bodies are plain text (`Content-Type: text/plain`).

```bash
# Turn 1: introduce yourself
curl -s -X POST http://localhost:8080/chat/demo \
  -H 'Content-Type: text/plain' \
  -d 'My name is Mike. Reply in one short sentence.'

# Turn 2: same session, history is replayed
curl -s -X POST http://localhost:8080/chat/demo \
  -H 'Content-Type: text/plain' \
  -d 'What is my name? Reply in one short sentence.'

# A different session does not know Mike
curl -s -X POST http://localhost:8080/chat/other \
  -H 'Content-Type: text/plain' \
  -d 'What is my name? Reply in one short sentence.'
```

To see compaction and recall in action, send at least four turns to `/compact/{sessionId}` or `/recall/{sessionId}`, then ask about something stated in an early turn (e.g. a hotel name). A sample request collection is in [`requests.http`](requests.http) for VS Code's REST Client or IntelliJ's HTTP client.

## How it works

Each controller builds its own `ChatClient` because advisors are fixed at build time:

- `SessionAdvisors` loads the stored conversation before the call and saves the new turn afterwards.
- The concrete session is chosen per request with `.advisors(SessionAdvisors.session(sessionId))`, so one client serves many independent conversations.
- Compaction uses `TurnCountTrigger(3)` plus a `WindowCompactionStrategy` that keeps the most recent N turns and summarizes the rest.
- `/recall` adds `SessionRecallTools` and enables `sessionIdInToolContext(true)`; the latter passes the session id to the tool so it knows which conversation to search.

Sessions are stored in the Postgres database from `compose.yaml` (`chatmemory` / `chatuser` / `password`, exposed on host port `5532`) using the JDBC session repository. The database identifiers keep their original `chatmemory`/`chatuser` names; they are independent of the repository name. The schema is created automatically (`spring.ai.session.repository.jdbc.initialize-schema: always`).

### Verifying the schema

After the app has handled a few prompts, the Spring AI tables are populated. Inspect them with:

```bash
docker exec -it memory-postgres-1 psql -U chatuser -d chatmemory -c 'select * from ai_session;'
```

`ai_session` holds one row per conversation, including the `chat-1`, `chat-2`, `compact-1`, `recall-1`, and `smoke` sessions used above:

<img src="docs/images/ai-session.png" alt="ai_session table with one row per conversation" width="847">

`ai_session_event` stores the individual messages plus `COMPACTION` and `TOOL` events, which is how the model can search history that is no longer sent in the prompt:

<img src="docs/images/ai-session-event.png" alt="ai_session_event table with messages, compaction, and tool events" width="1000">

An in-memory repository alternative is commented out in `MemoryApplication.java` for quick experiments without Postgres.

## Tests

```bash
./mvnw test -Dspring.docker.compose.skip.in-tests=false
```

Spring Boot skips Docker Compose in tests by default, so a plain `./mvnw test` fails with `Failed to determine a suitable driver class`. The flag lets the test context start Postgres. Docker must be running.

## Configuration

All settings live in [`src/main/resources/application.yaml`](src/main/resources/application.yaml):

| Property | Default | Purpose |
| --- | --- | --- |
| `spring.ai.ollama.base-url` | `http://localhost:11434` | Ollama endpoint (`OLLAMA_BASE_URL`) |
| `spring.ai.ollama.chat.model` | `ministral-3` | Chat model (`OLLAMA_MODEL`) |
| `spring.ai.session.repository.jdbc.initialize-schema` | `always` | Create the session tables on startup |

The model must support tool calling for `/recall` to work.

## Layout

```text
src/main/java/dev/mike/memory/
  MemoryApplication.java       app entry point
  controller/
    ChatController.java        /chat/{sessionId}      full history
    CompactionController.java  /compact/{sessionId}   history + compaction
    RecallController.java      /recall/{sessionId}    compaction + search tool
src/main/resources/application.yaml
compose.yaml                   Postgres service
requests.http                  sample HTTP requests
```

Tests live in `src/test/java/dev/mike/memory/`.
