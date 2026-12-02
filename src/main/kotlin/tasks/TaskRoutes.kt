package com.ekenahmetfaruk.tasks

import com.ekenahmetfaruk.ErrorResponse
import com.ekenahmetfaruk.userId
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/** authenticate("auth-jwt") bloğunun içinde çağrılmalı. */
fun Route.taskRoutes(taskRepository: TaskRepository) {
    route("/tasks") {
        get {
            call.respond(taskRepository.findAll(call.userId()))
        }

        post {
            val request = call.receive<NewTask>()

            val error = titleError(request.title)
            if (error != null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse(error))
                return@post
            }

            val task = taskRepository.create(call.userId(), request.title.trim())
            call.respond(HttpStatusCode.Created, task)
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

            val titleError = request.title?.let { titleError(it) }
            if (titleError != null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse(titleError))
                return@patch
            }

            val updated = taskRepository.update(
                userId = call.userId(),
                taskId = taskId,
                title = request.title?.trim(),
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
