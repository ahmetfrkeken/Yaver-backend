package com.ekenahmetfaruk

import com.ekenahmetfaruk.assistant.ConversationRepository
import com.ekenahmetfaruk.assistant.assistantRoutes
import com.ekenahmetfaruk.auth.RefreshTokenRepository
import com.ekenahmetfaruk.auth.UserRepository
import com.ekenahmetfaruk.auth.authRoutes
import com.ekenahmetfaruk.categories.CategoryRepository
import com.ekenahmetfaruk.categories.categoryRoutes
import com.ekenahmetfaruk.tasks.TagRepository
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
    val refreshTokenRepository = RefreshTokenRepository(jwtConfig.refreshTokenTtl)
    val categoryRepository = CategoryRepository()
    val taskRepository = TaskRepository(TagRepository())
    val conversationRepository = ConversationRepository()

    routing {
        get("/health") {
            call.respondText("Yaver'in burada sapasağlam")
        }

        authRoutes(jwtConfig, userRepository, refreshTokenRepository)

        authenticate("auth-jwt") {
            taskRoutes(taskRepository, categoryRepository)
            categoryRoutes(categoryRepository)
            assistantRoutes(conversationRepository, taskRepository, categoryRepository)
        }
    }
}
