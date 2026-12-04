package com.ekenahmetfaruk

import com.ekenahmetfaruk.assistant.AssistantUnavailableException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.response.respond

/**
 * Route'larda yakalanmayan hataları da {"error": "..."} formatında döndürür.
 * Böylece istemci her hatada okunabilir bir mesaj alır.
 */
fun Application.configureStatusPages() {
    install(StatusPages) {
        // Kendi doğrulama kurallarımız (validationError)
        exception<ValidationException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(cause.message ?: "Geçersiz istek"))
        }

        exception<NotFoundException> { call, cause ->
            call.respond(HttpStatusCode.NotFound, ErrorResponse(cause.message ?: "Bulunamadı"))
        }

        exception<ConflictException> { call, cause ->
            call.respond(HttpStatusCode.Conflict, ErrorResponse(cause.message ?: "İstek mevcut durumla çelişiyor"))
        }

        // Gemini'ye ulaşılamadı, kota doldu veya anahtar ayarlı değil
        exception<AssistantUnavailableException> { call, cause ->
            call.respond(HttpStatusCode.ServiceUnavailable, ErrorResponse(cause.message ?: "Asistan şu an kullanılamıyor"))
        }

        // Bozuk JSON, eksik alan, yanlış tip
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Geçersiz istek"))
        }

        // Content-Type: application/json gönderilmemiş, gövde istenen tipe çevrilemiyor
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.UnsupportedMediaType, ErrorResponse("İstek JSON formatında olmalı"))
        }

        exception<Throwable> { call, cause ->
            call.application.log.error(
                "Beklenmeyen hata: ${call.request.httpMethod.value} ${call.request.uri}",
                cause
            )
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Sunucuda bir hata oluştu"))
        }
    }
}
