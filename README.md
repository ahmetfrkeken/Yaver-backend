# Yaver Backend

Backend for **Yaver**, a task manager with an AI assistant. Built with Kotlin and Ktor.
The Flutter client lives in a separate repo: [`yaver-flutter`](https://github.com/ahmetfrkeken/Yaver-flutter).

## Features
- User registration and login (BCrypt password hashing, JWT authentication)
- Persistent sessions: short-lived access tokens (15 min) plus rotating refresh tokens (30 days, stored hashed);
  reusing an old refresh token signs the user out on every device
- Per-user task CRUD (users can only access their own tasks)
- Rich tasks: note, due date, priority (`LOW` / `NORMAL` / `HIGH`), category and tags
- Categories with a name and colour; tags are free text, created and cleaned up automatically
- AI assistant (Gemini, function calling): manages tasks from natural language, conversations are stored;
  deletions are only proposed and run after the user confirms in the app
- PostgreSQL persistence with Exposed, schema migrations with Flyway
- Consistent error responses: every error is `{"error": "..."}`
- Integration tests against a throwaway PostgreSQL (Testcontainers)

## Tech stack
Kotlin, Ktor, Exposed, PostgreSQL, Flyway, Docker, JWT, Testcontainers, Google Gen AI Java SDK (Gemini)

## Project structure
```
src/main/kotlin/
├── auth/           # AuthRoutes, AuthModels, UserRepository (Users table)
├── tasks/          # TaskRoutes, TaskModels, TaskRepository, TagRepository
├── categories/     # CategoryRoutes, CategoryModels, CategoryRepository
├── assistant/      # AssistantRoutes, ConversationRepository, AssistantToolbox, GeminiAssistantModel
├── Database.kt     # Flyway migrate + Exposed connection
├── Security.kt     # JWT config and auth
├── StatusPages.kt  # unhandled errors -> {"error": "..."}
└── Routing.kt
src/main/resources/db/migration/   # V1__init.sql, V2__...
```

## Run locally
1. Start the database: `docker compose up -d`
2. Run the app from IntelliJ IDEA (`main.kt`) or with `./gradlew run`
   (pending migrations are applied on startup)
3. The API is available at `http://localhost:8080`

## Tests
Docker must be running; the tests start their own PostgreSQL container.
```bash
./gradlew test
```

## Database changes
Never edit a migration that has already run. Add a new file instead, e.g.
`src/main/resources/db/migration/V3__add_due_date.sql`, and update the matching Exposed table.

## Configuration
The defaults are for local development only. In production, set:
- `JWT_SECRET`: secret used to sign tokens
- `DB_PASSWORD`: database password
- `JWT_ACCESS_TOKEN_MINUTES` / `JWT_REFRESH_TOKEN_DAYS` (optional): token lifetimes, default 15 minutes and 30 days

AI assistant:
- `GEMINI_API_KEY`: Gemini API key from [Google AI Studio](https://aistudio.google.com/apikey).
  Without it the app still runs; only the assistant endpoints return `503`.
- `GEMINI_MODEL` (optional): defaults to `gemini-3.5-flash-lite` (fast, works well on the free tier for development); the target model is `gemini-4-hydrogen`

Note: on the Gemini free tier, Google may use the content you send to improve its products.

## API
| Method | Path | Auth | Description |
|---|---|---|---|
| GET | /health | No | Health check |
| POST | /auth/register | No | Create an account (201) |
| POST | /auth/login | No | Log in, returns `{"token", "refreshToken", "user"}` |
| POST | /auth/refresh | No | Body `{"refreshToken"}`; returns a new `{"token", "refreshToken"}`, the old refresh token stops working (`401` if invalid, expired or already used) |
| POST | /auth/logout | No | Body `{"refreshToken"}`; ends the session on this device (204) |
| GET | /auth/me | Yes | Current user |
| POST | /auth/delete-account | Yes | Permanently delete the account and all its data; body `{"password"}` (204, `403` if the password is wrong) |
| GET | /tasks | Yes | List my tasks |
| POST | /tasks | Yes | Create a task (201) |
| PUT | /tasks/{id} | Yes | Replace a task's details (omitted fields are cleared, `done` is kept) |
| PATCH | /tasks/{id} | Yes | Update a task's title and/or done |
| DELETE | /tasks/{id} | Yes | Delete a task |
| GET | /categories | Yes | List my categories |
| POST | /categories | Yes | Create a category (201, 409 if the name exists) |
| PUT | /categories/{id} | Yes | Rename / recolour a category |
| DELETE | /categories/{id} | Yes | Delete a category (its tasks become uncategorized) |
| GET | /conversations | Yes | List my assistant conversations (newest first) |
| POST | /conversations | Yes | Start a conversation (201) |
| DELETE | /conversations/{id} | Yes | Delete a conversation and its messages |
| GET | /conversations/{id}/messages | Yes | Messages of a conversation |
| POST | /conversations/{id}/messages | Yes | Send a message, returns the assistant's reply (`503` if the assistant is unavailable) |
| POST | /conversations/{id}/messages/{messageId}/confirm | Yes | Confirm a proposed deletion (`409` if already resolved) |
| POST | /conversations/{id}/messages/{messageId}/cancel | Yes | Reject a proposed deletion |

Task body for `POST` / `PUT`:
```json
{
  "title": "Write the report",
  "note": "Before Monday's meeting",
  "dueDate": "2026-12-03",
  "priority": "HIGH",
  "categoryId": 1,
  "tags": ["work", "urgent"]
}
```
Only `title` is required. Tags are matched case-insensitively; a tag no task uses anymore is deleted.

Assistant message body: `{"content": "Remind me to write the report tomorrow", "today": "2026-12-03"}`.
`today` is the device's date, used to resolve "tomorrow", "Friday" and so on.
The response contains the saved user message, the assistant's reply and `tasksChanged`.
If the reply proposes a deletion, it carries `action: {"type": "DELETE_TASKS", "status": "PENDING", "tasks": [...]}`.

## Roadmap
- [x] Richer tasks: due date, priority, note, categories, tags
- [x] AI assistant (natural language to task actions via tool use)
- [ ] Deployment
