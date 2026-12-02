package com.ekenahmetfaruk

import com.ekenahmetfaruk.auth.UserRepository
import com.ekenahmetfaruk.auth.authRoutes
import com.ekenahmetfaruk.tasks.TaskRepository
import com.ekenahmetfaruk.tasks.taskRoutes
import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

fun Application.configureRouting() {
    val jwtConfig = loadJwtConfig()
    val userRepository = UserRepository()
    val taskRepository = TaskRepository()

    routing {
        get("/health") {
            call.respondText("Yaver'in burada sapasağlam")
        }

        authRoutes(jwtConfig, userRepository)

        authenticate("auth-jwt") {
            taskRoutes(taskRepository)
        }
    }
}
