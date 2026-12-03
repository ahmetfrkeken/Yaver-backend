package com.ekenahmetfaruk

import com.ekenahmetfaruk.tasks.MAX_TITLE_LENGTH
import com.ekenahmetfaruk.tasks.Task
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TaskRoutesTest {

    @Test
    fun `token olmadan gorevlere erisilemez`() = yaverTestApplication {
        assertEquals(HttpStatusCode.Unauthorized, client.get("/tasks").status)
    }

    @Test
    fun `gorev ekle, guncelle, sil`() = yaverTestApplication {
        val token = client.registerAndLogin()

        // Ekle: başlık trim edilir, 201 döner
        val created = client.postJson("/tasks", """{"title":"  Süt al  "}""", token)
        assertEquals(HttpStatusCode.Created, created.status)
        val task = json.decodeFromString<Task>(created.bodyAsText())
        assertEquals("Süt al", task.title)
        assertEquals(false, task.done)

        // Listele
        val list = json.decodeFromString<List<Task>>(client.get("/tasks") { bearerAuth(token) }.bodyAsText())
        assertEquals(listOf(task), list)

        // Tamamlandı yap
        val patched = client.patch("/tasks/${task.id}") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"done":true}""")
        }
        assertEquals(HttpStatusCode.OK, patched.status)
        val patchedTask = json.decodeFromString<Task>(patched.bodyAsText())
        assertEquals(task.copy(done = true, updatedAt = patchedTask.updatedAt), patchedTask)

        // Sil
        assertEquals(HttpStatusCode.OK, client.delete("/tasks/${task.id}") { bearerAuth(token) }.status)
        assertEquals("[]", client.get("/tasks") { bearerAuth(token) }.bodyAsText())
    }

    @Test
    fun `gecersiz basliklar reddedilir`() = yaverTestApplication {
        val token = client.registerAndLogin()

        val blank = client.postJson("/tasks", """{"title":"   "}""", token)
        assertEquals(HttpStatusCode.BadRequest, blank.status)
        assertEquals("""{"error":"Başlık boş olamaz"}""", blank.bodyAsText())

        val tooLong = client.postJson("/tasks", """{"title":"${"a".repeat(MAX_TITLE_LENGTH + 1)}"}""", token)
        assertEquals(HttpStatusCode.BadRequest, tooLong.status)

        val maxLength = client.postJson("/tasks", """{"title":"${"a".repeat(MAX_TITLE_LENGTH)}"}""", token)
        assertEquals(HttpStatusCode.Created, maxLength.status)

        val id = json.decodeFromString<Task>(maxLength.bodyAsText()).id
        val blankPatch = client.patch("/tasks/$id") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"title":""}""")
        }
        assertEquals(HttpStatusCode.BadRequest, blankPatch.status)
    }

    @Test
    fun `bos PATCH ve gecersiz id reddedilir`() = yaverTestApplication {
        val token = client.registerAndLogin()

        val emptyPatch = client.patch("/tasks/1") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals(HttpStatusCode.BadRequest, emptyPatch.status)

        assertEquals(HttpStatusCode.BadRequest, client.delete("/tasks/abc") { bearerAuth(token) }.status)
    }

    @Test
    fun `kullanici baskasinin gorevini goremez ve degistiremez`() = yaverTestApplication {
        val owner = client.registerAndLogin()
        val other = client.registerAndLogin()

        val created = client.postJson("/tasks", """{"title":"Gizli görev"}""", owner)
        val taskId = json.decodeFromString<Task>(created.bodyAsText()).id

        assertEquals("[]", client.get("/tasks") { bearerAuth(other) }.bodyAsText())

        val patch = client.patch("/tasks/$taskId") {
            bearerAuth(other)
            contentType(ContentType.Application.Json)
            setBody("""{"done":true}""")
        }
        assertEquals(HttpStatusCode.NotFound, patch.status)
        assertEquals(HttpStatusCode.NotFound, client.delete("/tasks/$taskId") { bearerAuth(other) }.status)

        // Sahibinde görev değişmeden duruyor
        val ownerTasks = json.decodeFromString<List<Task>>(client.get("/tasks") { bearerAuth(owner) }.bodyAsText())
        assertTrue(ownerTasks.single().let { it.id == taskId && !it.done })
    }

    @Test
    fun `JSON olmayan istek 415 doner`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val response = client.post("/tasks") {
            bearerAuth(token)
            contentType(ContentType.Text.Plain)
            setBody("merhaba")
        }
        assertEquals(HttpStatusCode.UnsupportedMediaType, response.status)
        assertEquals("""{"error":"İstek JSON formatında olmalı"}""", response.bodyAsText())
    }
}
