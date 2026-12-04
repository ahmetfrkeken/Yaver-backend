package com.ekenahmetfaruk.assistant

import io.ktor.server.application.Application
import io.ktor.server.application.log
import io.ktor.util.AttributeKey

/** Uygulamanın kullandığı model. Testler buraya sahte bir model koyar. */
val AssistantModelKey = AttributeKey<AssistantModel>("AssistantModel")

/**
 * GEMINI_API_KEY ortam değişkeni varsa Gemini modelini hazırlar.
 * Anahtar yoksa uygulama yine çalışır, sadece asistan uçları 503 döner.
 * Anahtar application.yaml'a yazılmaz; böylece yanlışlıkla git'e girmez.
 */
fun Application.configureAssistant() {
    if (attributes.contains(AssistantModelKey)) return

    val apiKey = System.getenv("GEMINI_API_KEY")
    if (apiKey.isNullOrBlank()) {
        log.warn("GEMINI_API_KEY ayarlı değil, asistan kapalı")
        return
    }

    val model = environment.config.property("gemini.model").getString()
    attributes.put(AssistantModelKey, GeminiAssistantModel(apiKey, model))
    log.info("Asistan hazır: {}", model)
}
