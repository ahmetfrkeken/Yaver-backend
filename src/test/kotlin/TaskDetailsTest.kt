package com.ekenahmetfaruk

import com.ekenahmetfaruk.auth.UserResponse
import com.ekenahmetfaruk.categories.Category
import com.ekenahmetfaruk.tasks.Priority
import com.ekenahmetfaruk.tasks.Tags
import com.ekenahmetfaruk.tasks.Task
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Faz 1: son tarih, öncelik, not, kategori ve etiketler */
class TaskDetailsTest {

    private suspend fun HttpClient.putJson(path: String, body: String, token: String): HttpResponse =
        put(path) {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpClient.createCategory(token: String, name: String = "İş"): Category {
        val response = postJson("/categories", """{"name":"$name","color":"#3366cc"}""", token)
        return json.decodeFromString(response.bodyAsText())
    }

    private suspend fun HttpClient.userIdOf(token: String): Int =
        json.decodeFromString<UserResponse>(get("/auth/me") { bearerAuth(token) }.bodyAsText()).id

    private fun tagNamesInDb(userId: Int): List<String> = transaction {
        Tags.selectAll().where { Tags.userId eq userId }.map { it[Tags.name] }.sorted()
    }

    @Test
    fun `sadece baslikla olusturulan gorev varsayilan degerleri alir`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val task = json.decodeFromString<Task>(client.postJson("/tasks", """{"title":"Basit"}""", token).bodyAsText())

        assertNull(task.note)
        assertNull(task.dueDate)
        assertNull(task.categoryId)
        assertEquals(Priority.NORMAL, task.priority)
        assertEquals(emptyList(), task.tags)
        assertEquals(task.createdAt, task.updatedAt)
        Instant.parse(task.createdAt) // ISO-8601 olmalı
    }

    @Test
    fun `tum alanlarla gorev olusturulur ve listede doner`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val category = client.createCategory(token)

        val response = client.postJson(
            "/tasks",
            """{"title":"Rapor","note":"  Pazartesiye  ","dueDate":"2026-12-31","priority":"HIGH",
               "categoryId":${category.id},"tags":["#acil"," Acil ","iş raporu",""]}""",
            token
        )
        assertEquals(HttpStatusCode.Created, response.status)
        val task = json.decodeFromString<Task>(response.bodyAsText())

        assertEquals("Pazartesiye", task.note)
        assertEquals("2026-12-31", task.dueDate)
        assertEquals(Priority.HIGH, task.priority)
        assertEquals(category.id, task.categoryId)
        // "#acil" ve " Acil " aynı etiket, boş etiket atlanır
        assertEquals(listOf("acil", "iş raporu"), task.tags)

        val list = json.decodeFromString<List<Task>>(client.get("/tasks") { bearerAuth(token) }.bodyAsText())
        assertEquals(listOf(task), list)
    }

    @Test
    fun `PUT tum alanlari degistirir, gonderilmeyenleri bosaltir, done'a dokunmaz`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val category = client.createCategory(token)
        val created = json.decodeFromString<Task>(
            client.postJson(
                "/tasks",
                """{"title":"Eski","note":"not","dueDate":"2026-12-31","categoryId":${category.id},"tags":["a","b"]}""",
                token
            ).bodyAsText()
        )
        client.patch("/tasks/${created.id}") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"done":true}""")
        }

        val response = client.putJson("/tasks/${created.id}", """{"title":"Yeni","priority":"LOW","tags":["b","c"]}""", token)
        assertEquals(HttpStatusCode.OK, response.status)
        val updated = json.decodeFromString<Task>(response.bodyAsText())

        assertEquals("Yeni", updated.title)
        assertTrue(updated.done)
        assertNull(updated.note)
        assertNull(updated.dueDate)
        assertNull(updated.categoryId)
        assertEquals(Priority.LOW, updated.priority)
        assertEquals(listOf("b", "c"), updated.tags)
        assertEquals(created.createdAt, updated.createdAt)
        assertTrue(Instant.parse(updated.updatedAt) > Instant.parse(created.updatedAt))
    }

    @Test
    fun `kullanilmayan etiketler silinir, ayni etiket gorevler arasinda paylasilir`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val userId = client.userIdOf(token)

        val first = json.decodeFromString<Task>(
            client.postJson("/tasks", """{"title":"1","tags":["ortak","tek"]}""", token).bodyAsText()
        )
        val second = json.decodeFromString<Task>(
            client.postJson("/tasks", """{"title":"2","tags":["Ortak"]}""", token).bodyAsText()
        )
        // İkinci görev mevcut etiketi kullanır, ilk yazılış hali korunur
        assertEquals(listOf("ortak"), second.tags)
        assertEquals(listOf("ortak", "tek"), tagNamesInDb(userId))

        client.putJson("/tasks/${first.id}", """{"title":"1","tags":[]}""", token)
        assertEquals(listOf("ortak"), tagNamesInDb(userId))

        client.delete("/tasks/${second.id}") { bearerAuth(token) }
        assertEquals(emptyList(), tagNamesInDb(userId))
    }

    @Test
    fun `gecersiz alanlar reddedilir`() = yaverTestApplication {
        val token = client.registerAndLogin()

        suspend fun expectError(body: String, message: String) {
            val response = client.postJson("/tasks", body, token)
            assertEquals(HttpStatusCode.BadRequest, response.status, body)
            assertEquals("""{"error":"$message"}""", response.bodyAsText(), body)
        }

        expectError("""{"title":"x","dueDate":"31.12.2026"}""", "Tarih YYYY-AA-GG biçiminde olmalı")
        expectError("""{"title":"x","dueDate":"2026-02-30"}""", "Tarih YYYY-AA-GG biçiminde olmalı")
        expectError("""{"title":"x","note":"${"n".repeat(1001)}"}""", "Not en fazla 1000 karakter olabilir")
        expectError("""{"title":"x","tags":["${"t".repeat(31)}"]}""", "Etiket en fazla 30 karakter olabilir")
        expectError(
            """{"title":"x","tags":[${(1..11).joinToString(",") { "\"e$it\"" }}]}""",
            "Bir göreve en fazla 10 etiket eklenebilir"
        )
        expectError("""{"title":"x","categoryId":999999}""", "Kategori bulunamadı")
        expectError("""{"title":"x","priority":"ACIL"}""", "Geçersiz istek")
    }

    @Test
    fun `baska kullanicinin kategorisi kullanilamaz`() = yaverTestApplication {
        val owner = client.registerAndLogin()
        val other = client.registerAndLogin()
        val category = client.createCategory(owner)

        val response = client.postJson("/tasks", """{"title":"x","categoryId":${category.id}}""", other)
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("""{"error":"Kategori bulunamadı"}""", response.bodyAsText())
    }

    @Test
    fun `PUT olmayan gorev icin 404 doner`() = yaverTestApplication {
        val token = client.registerAndLogin()
        assertEquals(HttpStatusCode.NotFound, client.putJson("/tasks/999999", """{"title":"x"}""", token).status)
    }
}
