package com.ekenahmetfaruk.categories

import com.ekenahmetfaruk.ErrorResponse
import com.ekenahmetfaruk.userId
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/** authenticate("auth-jwt") bloğunun içinde çağrılmalı. */
fun Route.categoryRoutes(categoryRepository: CategoryRepository) {
    route("/categories") {
        get {
            call.respond(categoryRepository.findAll(call.userId()))
        }

        post {
            val userId = call.userId()
            val input = call.receive<CategoryInput>().validate()

            if (categoryRepository.nameTaken(userId, input.name)) {
                call.respond(HttpStatusCode.Conflict, ErrorResponse("Bu isimde bir kategori zaten var"))
                return@post
            }

            call.respond(HttpStatusCode.Created, categoryRepository.create(userId, input))
        }

        put("/{id}") {
            val userId = call.userId()
            val categoryId = call.parameters["id"]?.toIntOrNull()
            if (categoryId == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("Geçersiz kategori numarası"))
                return@put
            }

            val input = call.receive<CategoryInput>().validate()
            if (categoryRepository.nameTaken(userId, input.name, exceptId = categoryId)) {
                call.respond(HttpStatusCode.Conflict, ErrorResponse("Bu isimde bir kategori zaten var"))
                return@put
            }

            val updated = categoryRepository.update(userId, categoryId, input)
            if (updated == null) {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Kategori bulunamadı"))
            } else {
                call.respond(updated)
            }
        }

        delete("/{id}") {
            val categoryId = call.parameters["id"]?.toIntOrNull()
            if (categoryId == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("Geçersiz kategori numarası"))
                return@delete
            }

            if (categoryRepository.delete(call.userId(), categoryId)) {
                call.respond(HttpStatusCode.OK)
            } else {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Kategori bulunamadı"))
            }
        }
    }
}
