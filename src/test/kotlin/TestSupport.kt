package com.ekenahmetfaruk

import com.ekenahmetfaruk.assistant.AssistantModel
import com.ekenahmetfaruk.assistant.AssistantModelKey
import com.ekenahmetfaruk.assistant.AssistantUnavailableException
import com.ekenahmetfaruk.auth.LoginResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.config.mergeWith
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID

/**
 * Testler Docker'da geçici bir Postgres açar (Testcontainers), geliştirme veritabanına dokunmaz.
 * Container tüm testler için bir kez başlar; her test kendi kullanıcısını oluşturduğu için birbirini etkilemez.
 */
object TestDatabase {
    val container: PostgreSQLContainer by lazy {
        PostgreSQLContainer("postgres:17").also { it.start() }
    }
}

/** Testlerde varsayılan model: hiçbir zaman gerçek Gemini'ye istek atılmaz. */
private val unavailableModel = AssistantModel { _, _, _, _ ->
    throw AssistantUnavailableException("Testte model yok")
}

/**
 * Gerçek application.yaml + test veritabanı ile uygulamayı ayağa kaldırır.
 * [assistant] verilirse asistan uçları bu sahte modeli kullanır.
 */
fun yaverTestApplication(
    assistant: AssistantModel = unavailableModel,
    block: suspend ApplicationTestBuilder.() -> Unit,
) = testApplication {
    val db = TestDatabase.container
    environment {
        config = ApplicationConfig("application.yaml").mergeWith(
            MapApplicationConfig(
                "database.url" to db.jdbcUrl,
                "database.user" to db.username,
                "database.password" to db.password,
            )
        )
    }
    // Makinede GEMINI_API_KEY olsa bile testler sahte modeli kullanır
    application { attributes.put(AssistantModelKey, assistant) }
    block()
}

val json = Json { ignoreUnknownKeys = true }

fun uniqueEmail() = "test-${UUID.randomUUID()}@yaver.dev"

suspend fun HttpClient.postJson(path: String, body: String, token: String? = null): HttpResponse =
    post(path) {
        contentType(ContentType.Application.Json)
        token?.let { bearerAuth(it) }
        setBody(body)
    }

/** Yeni bir kullanıcı kaydeder, giriş yapar ve token'ı döner. */
suspend fun HttpClient.registerAndLogin(email: String = uniqueEmail(), password: String = "testsifre123"): String {
    val credentials = """{"email":"$email","password":"$password"}"""
    postJson("/auth/register", credentials)
    val response = postJson("/auth/login", credentials)
    return json.decodeFromString<LoginResponse>(response.bodyAsText()).token
}
