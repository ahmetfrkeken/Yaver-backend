package com.ekenahmetfaruk.tasks

import com.ekenahmetfaruk.ErrorResponse
import com.ekenahmetfaruk.categories.CategoryRepository
import com.ekenahmetfaruk.userId
import com.ekenahmetfaruk.validationError
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/** authenticate("auth-jwt") bloğunun içinde çağrılmalı. */
fun Route.taskRoutes(taskRepository: TaskRepository, categoryRepository: CategoryRepository) {

    /** Doğrular ve kategorinin bu kullanıcıya ait olduğunu kontrol eder. */
    fun TaskInput.validateFor(userId: Int): ValidTaskInput {
        val valid = validate()
        if (valid.categoryId != null && !categoryRepository.exists(userId, valid.categoryId)) {
            validationError("Kategori bulunamadı")
        }
        return valid
    }

    route("/tasks") {
        get {
            call.respond(taskRepository.findAll(call.userId()))
        }

        post {
            val userId = call.userId()
            val input = call.receive<TaskInput>().validateFor(userId)
            call.respond(HttpStatusCode.Created, taskRepository.create(userId, input))
        }

        put("/{id}") {
            val userId = call.userId()
            val taskId = call.parameters["id"]?.toIntOrNull()
            if (taskId == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("Geçersiz görev numarası"))
                return@put
            }

            val input = call.receive<TaskInput>().validateFor(userId)
            val updated = taskRepository.replace(userId, taskId, input)

            if (updated == null) {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Görev bulunamadı"))
            } else {
                call.respond(updated)
            }
        }

        patch("/{id}") {
            val taskId = call.parameters["id"]?.toIntOrNull()
            if (taskId == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("Geçersiz görev numarası"))
                return@patch
            }

            val request = call.receive<UpdateTask>()
            if (request.title == null && request.done == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("Değiştirilecek bir alan gönderin"))
                return@patch
            }

            val updated = taskRepository.update(
                userId = call.userId(),
                taskId = taskId,
                title = request.title?.let { validateTitle(it) },
                done = request.done,
            )

            if (updated == null) {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Görev bulunamadı"))
            } else {
                call.respond(updated)
            }
        }

        delete("/{id}") {
            val taskId = call.parameters["id"]?.toIntOrNull()
            if (taskId == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("Geçersiz görev numarası"))
                return@delete
            }

            if (taskRepository.delete(call.userId(), taskId)) {
                call.respond(HttpStatusCode.OK)
            } else {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Görev bulunamadı"))
            }
        }
    }
}
