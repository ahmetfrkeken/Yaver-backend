# Yaver Backend

Backend for **Yaver**, a task manager with an AI assistant. Built with Kotlin and Ktor.
The Flutter client lives in a separate repo: [`yaver-flutter`](https://github.com/ahmetfrkeken/Yaver-flutter).

## Features
- User registration and login (BCrypt password hashing, JWT authentication)
- Per-user task CRUD (users can only access their own tasks)
- PostgreSQL persistence with Exposed, schema migrations with Flyway
- Consistent error responses: every error is `{"error": "..."}`
- Integration tests against a throwaway PostgreSQL (Testcontainers)

## Tech stack
Kotlin, Ktor, Exposed, PostgreSQL, Flyway, Docker, JWT, Testcontainers

## Project structure
```
src/main/kotlin/
├── auth/           # AuthRoutes, AuthModels, UserRepository (Users table)
├── tasks/          # TaskRoutes, TaskModels, TaskRepository (Tasks table)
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
| PATCH | /tasks/{id} | Yes | Update a task's title and/or done |
| DELETE | /tasks/{id} | Yes | Delete a task |

## Roadmap
- [ ] Richer tasks: due date, priority, note
- [ ] AI assistant (natural language to task actions via tool use)
- [ ] Deployment
