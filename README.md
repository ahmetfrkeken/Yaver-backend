# Yaver Backend

Backend for **Yaver**, a task manager with an AI assistant. Built with Kotlin and Ktor.
The Flutter client lives in a separate repo: [`yaver-flutter`](https://github.com/ahmetfrkeken/Yaver-flutter).

## Features
- User registration and login (BCrypt password hashing, JWT authentication)
- Per-user task CRUD (users can only access their own tasks)
- Rich tasks: note, due date, priority (`LOW` / `NORMAL` / `HIGH`), category and tags
- Categories with a name and colour; tags are free text, created and cleaned up automatically
- PostgreSQL persistence with Exposed, schema migrations with Flyway
- Consistent error responses: every error is `{"error": "..."}`
- Integration tests against a throwaway PostgreSQL (Testcontainers)

## Tech stack
Kotlin, Ktor, Exposed, PostgreSQL, Flyway, Docker, JWT, Testcontainers

## Project structure
```
src/main/kotlin/
├── auth/           # AuthRoutes, AuthModels, UserRepository (Users table)
├── tasks/          # TaskRoutes, TaskModels, TaskRepository, TagRepository
├── categories/     # CategoryRoutes, CategoryModels, CategoryRepository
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

## API
| Method | Path | Auth | Description |
|---|---|---|---|
| GET | /health | No | Health check |
| POST | /auth/register | No | Create an account (201) |
| POST | /auth/login | No | Log in, returns a JWT |
| GET | /auth/me | Yes | Current user |
| GET | /tasks | Yes | List my tasks |
| POST | /tasks | Yes | Create a task (201) |
| PUT | /tasks/{id} | Yes | Replace a task's details (omitted fields are cleared, `done` is kept) |
| PATCH | /tasks/{id} | Yes | Update a task's title and/or done |
| DELETE | /tasks/{id} | Yes | Delete a task |
| GET | /categories | Yes | List my categories |
| POST | /categories | Yes | Create a category (201, 409 if the name exists) |
| PUT | /categories/{id} | Yes | Rename / recolour a category |
| DELETE | /categories/{id} | Yes | Delete a category (its tasks become uncategorized) |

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

## Roadmap
- [x] Richer tasks: due date, priority, note, categories, tags
- [ ] AI assistant (natural language to task actions via tool use)
- [ ] Deployment
