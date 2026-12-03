package com.ekenahmetfaruk

import com.ekenahmetfaruk.categories.Category
import com.ekenahmetfaruk.tasks.Task
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CategoryRoutesTest {

    @Test
    fun `token olmadan kategorilere erisilemez`() = yaverTestApplication {
        assertEquals(HttpStatusCode.Unauthorized, client.get("/categories").status)
    }

    @Test
    fun `kategori ekle, listele, guncelle, sil`() = yaverTestApplication {
        val token = client.registerAndLogin()

        val created = client.postJson("/categories", """{"name":"  Ev   işleri ","color":"#a1b2c3"}""", token)
        assertEquals(HttpStatusCode.Created, created.status)
        val category = json.decodeFromString<Category>(created.bodyAsText())
        assertEquals("Ev işleri", category.name)
        assertEquals("#A1B2C3", category.color)

        val list = json.decodeFromString<List<Category>>(client.get("/categories") { bearerAuth(token) }.bodyAsText())
        assertEquals(listOf(category), list)

        val updated = client.put("/categories/${category.id}") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Ev","color":"#000000"}""")
        }
        assertEquals(HttpStatusCode.OK, updated.status)
        assertEquals(Category(category.id, "Ev", "#000000"), json.decodeFromString<Category>(updated.bodyAsText()))

        assertEquals(HttpStatusCode.OK, client.delete("/categories/${category.id}") { bearerAuth(token) }.status)
        assertEquals("[]", client.get("/categories") { bearerAuth(token) }.bodyAsText())
    }

    @Test
    fun `ayni isimde ikinci kategori eklenemez`() = yaverTestApplication {
        val token = client.registerAndLogin()
        client.postJson("/categories", """{"name":"Okul","color":"#112233"}""", token)

        val duplicate = client.postJson("/categories", """{"name":"okul","color":"#445566"}""", token)
        assertEquals(HttpStatusCode.Conflict, duplicate.status)
        assertEquals("""{"error":"Bu isimde bir kategori zaten var"}""", duplicate.bodyAsText())

        // Başka bir kullanıcı aynı ismi kullanabilir
        val other = client.registerAndLogin()
        assertEquals(
            HttpStatusCode.Created,
            client.postJson("/categories", """{"name":"Okul","color":"#112233"}""", other).status
        )
    }

    @Test
    fun `gecersiz kategori reddedilir`() = yaverTestApplication {
        val token = client.registerAndLogin()

        val blank = client.postJson("/categories", """{"name":"  ","color":"#112233"}""", token)
        assertEquals("""{"error":"Kategori adı boş olamaz"}""", blank.bodyAsText())

        val badColor = client.postJson("/categories", """{"name":"Ev","color":"kırmızı"}""", token)
        assertEquals(HttpStatusCode.BadRequest, badColor.status)
        assertEquals("""{"error":"Renk #RRGGBB biçiminde olmalı"}""", badColor.bodyAsText())
    }

    @Test
    fun `kategori silinince gorevleri kategorisiz kalir`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val category = json.decodeFromString<Category>(
            client.postJson("/categories", """{"name":"Spor","color":"#00AA00"}""", token).bodyAsText()
        )
        client.postJson("/tasks", """{"title":"Koşu","categoryId":${category.id}}""", token)

        client.delete("/categories/${category.id}") { bearerAuth(token) }

        val task = json.decodeFromString<List<Task>>(client.get("/tasks") { bearerAuth(token) }.bodyAsText()).single()
        assertEquals("Koşu", task.title)
        assertNull(task.categoryId)
    }

    @Test
    fun `kullanici baskasinin kategorisini goremez ve degistiremez`() = yaverTestApplication {
        val owner = client.registerAndLogin()
        val other = client.registerAndLogin()
        val category = json.decodeFromString<Category>(
            client.postJson("/categories", """{"name":"Gizli","color":"#123456"}""", owner).bodyAsText()
        )

        assertEquals("[]", client.get("/categories") { bearerAuth(other) }.bodyAsText())

        val update = client.put("/categories/${category.id}") {
            bearerAuth(other)
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Ele geçti","color":"#123456"}""")
        }
        assertEquals(HttpStatusCode.NotFound, update.status)
        assertEquals(HttpStatusCode.NotFound, client.delete("/categories/${category.id}") { bearerAuth(other) }.status)
    }
}
