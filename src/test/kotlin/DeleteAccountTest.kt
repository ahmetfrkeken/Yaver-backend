package com.ekenahmetfaruk

import com.ekenahmetfaruk.assistant.Conversations
import com.ekenahmetfaruk.auth.UserResponse
import com.ekenahmetfaruk.categories.Categories
import com.ekenahmetfaruk.tasks.Tags
import com.ekenahmetfaruk.tasks.Tasks
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals

class DeleteAccountTest {

    private val password = "testsifre123"

    private fun rowsOf(table: Table, userColumn: org.jetbrains.exposed.v1.core.Column<Int>, userId: Int): Long =
        transaction { table.selectAll().where { userColumn eq userId }.count() }

    @Test
    fun `hesap silinince kullanicinin tum verisi gider ve token gecersiz olur`() = yaverTestApplication {
        val email = uniqueEmail()
        val token = client.registerAndLogin(email, password)
        val userId = json.decodeFromString<UserResponse>(client.get("/auth/me") { bearerAuth(token) }.bodyAsText()).id

        // Görev (etiketli, kategorili) ve sohbet oluştur
        val category = client.postJson("/categories", """{"name":"İş","color":"#112233"}""", token)
        val categoryId = Regex("\"id\":(\\d+)").find(category.bodyAsText())!!.groupValues[1]
        client.postJson("/tasks", """{"title":"Rapor","categoryId":$categoryId,"tags":["acil"]}""", token)
        client.postJson("/conversations", "{}", token)
        assertEquals(1, rowsOf(Tasks, Tasks.userId, userId))

        val response = client.postJson("/auth/delete-account", """{"password":"$password"}""", token)
        assertEquals(HttpStatusCode.NoContent, response.status)

        assertEquals(0, rowsOf(Tasks, Tasks.userId, userId))
        assertEquals(0, rowsOf(Categories, Categories.userId, userId))
        assertEquals(0, rowsOf(Tags, Tags.userId, userId))
        assertEquals(0, rowsOf(Conversations, Conversations.userId, userId))

        // Eski token artık geçmez, aynı bilgilerle giriş de yapılamaz
        assertEquals(HttpStatusCode.Unauthorized, client.get("/tasks") { bearerAuth(token) }.status)
        val login = client.postJson("/auth/login", """{"email":"$email","password":"$password"}""")
        assertEquals(HttpStatusCode.Unauthorized, login.status)
    }

    @Test
    fun `yanlis sifreyle hesap silinmez ve 403 doner`() = yaverTestApplication {
        val token = client.registerAndLogin(password = password)

        val response = client.postJson("/auth/delete-account", """{"password":"yanlis-sifre"}""", token)
        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals("""{"error":"Şifre yanlış"}""", response.bodyAsText())

        assertEquals(HttpStatusCode.OK, client.get("/auth/me") { bearerAuth(token) }.status)
    }

    @Test
    fun `token olmadan hesap silinemez`() = yaverTestApplication {
        val response = client.postJson("/auth/delete-account", """{"password":"$password"}""")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `baska kullanicinin verisine dokunulmaz`() = yaverTestApplication {
        val token = client.registerAndLogin(password = password)
        val other = client.registerAndLogin(password = password)
        client.postJson("/tasks", """{"title":"Diğerinin görevi"}""", other)

        client.postJson("/auth/delete-account", """{"password":"$password"}""", token)

        val tasks = client.get("/tasks") { bearerAuth(other) }
        assertEquals(HttpStatusCode.OK, tasks.status)
        assertEquals(true, tasks.bodyAsText().contains("Diğerinin görevi"))
    }
}
