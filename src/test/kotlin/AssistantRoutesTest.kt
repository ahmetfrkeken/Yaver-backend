package com.ekenahmetfaruk

import com.ekenahmetfaruk.assistant.ActionResponse
import com.ekenahmetfaruk.assistant.ActionStatus
import com.ekenahmetfaruk.assistant.ActionType
import com.ekenahmetfaruk.assistant.AssistantModel
import com.ekenahmetfaruk.assistant.AssistantToolbox
import com.ekenahmetfaruk.assistant.AssistantUnavailableException
import com.ekenahmetfaruk.assistant.ChatMessage
import com.ekenahmetfaruk.assistant.ChatTurn
import com.ekenahmetfaruk.assistant.Conversation
import com.ekenahmetfaruk.assistant.MessageRole
import com.ekenahmetfaruk.assistant.SendMessageResponse
import com.ekenahmetfaruk.tasks.Priority
import com.ekenahmetfaruk.tasks.Task
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Testte gerçek Gemini yerine kullanılan model: her mesajda [script] çalışır, gelen istekleri kaydeder. */
private class ScriptedModel(private val script: (Request) -> String) : AssistantModel {
    data class Request(
        val systemPrompt: String,
        val history: List<ChatTurn>,
        val userMessage: String,
        val toolbox: AssistantToolbox,
    )

    val requests = mutableListOf<Request>()

    override fun reply(systemPrompt: String, history: List<ChatTurn>, userMessage: String, toolbox: AssistantToolbox): String {
        val request = Request(systemPrompt, history, userMessage, toolbox)
        requests += request
        return script(request)
    }
}

class AssistantRoutesTest {

    private suspend fun HttpClient.createConversation(token: String): Conversation =
        json.decodeFromString(post("/conversations") { bearerAuth(token) }.bodyAsText())

    private suspend fun HttpClient.send(token: String, conversationId: Int, content: String, today: String? = null): HttpResponse {
        val todayField = today?.let { ""","today":"$it"""" }.orEmpty()
        return postJson("/conversations/$conversationId/messages", """{"content":"$content"$todayField}""", token)
    }

    private suspend fun HttpClient.tasks(token: String): List<Task> =
        json.decodeFromString(get("/tasks") { bearerAuth(token) }.bodyAsText())

    private suspend fun HttpClient.messages(token: String, conversationId: Int): List<ChatMessage> =
        json.decodeFromString(get("/conversations/$conversationId/messages") { bearerAuth(token) }.bodyAsText())

    @Test
    fun `sohbet olusturulur, listelenir ve silinir`() = yaverTestApplication {
        val token = client.registerAndLogin()

        val response = client.post("/conversations") { bearerAuth(token) }
        assertEquals(HttpStatusCode.Created, response.status)
        val conversation = json.decodeFromString<Conversation>(response.bodyAsText())
        assertEquals("Yeni sohbet", conversation.title)

        val list = json.decodeFromString<List<Conversation>>(client.get("/conversations") { bearerAuth(token) }.bodyAsText())
        assertEquals(listOf(conversation.id), list.map { it.id })

        assertEquals(HttpStatusCode.OK, client.delete("/conversations/${conversation.id}") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/conversations/${conversation.id}/messages") { bearerAuth(token) }.status)
    }

    @Test
    fun `baska kullanicinin sohbetine erisilemez`() = yaverTestApplication {
        val owner = client.registerAndLogin()
        val other = client.registerAndLogin()
        val conversation = client.createConversation(owner)

        assertEquals(HttpStatusCode.NotFound, client.get("/conversations/${conversation.id}/messages") { bearerAuth(other) }.status)
        assertEquals(HttpStatusCode.NotFound, client.send(other, conversation.id, "merhaba").status)
        assertEquals(HttpStatusCode.NotFound, client.delete("/conversations/${conversation.id}") { bearerAuth(other) }.status)
    }

    @Test
    fun `asistan arac cagirarak gorev olusturur ve sohbet kaydedilir`() {
        val model = ScriptedModel { request ->
            val result = request.toolbox.execute(
                "create_task",
                // Gemini sayıları Double olarak gönderebilir
                mapOf("title" to "Rapor yaz", "due_date" to "2026-12-04", "priority" to "high", "tags" to listOf("#iş")),
            )
            assertNull(result["error"])
            "Yarın için \"Rapor yaz\" görevini ekledim."
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            val conversation = client.createConversation(token)

            val response = client.send(token, conversation.id, "Yarın rapor yazmam lazım, önemli", today = "2026-12-03")
            assertEquals(HttpStatusCode.OK, response.status)
            val body = json.decodeFromString<SendMessageResponse>(response.bodyAsText())

            assertTrue(body.tasksChanged)
            assertEquals(MessageRole.USER, body.userMessage.role)
            assertEquals("Yarın için \"Rapor yaz\" görevini ekledim.", body.reply.content)
            assertNull(body.reply.action)

            val task = client.tasks(token).single()
            assertEquals("Rapor yaz", task.title)
            assertEquals("2026-12-04", task.dueDate)
            assertEquals(Priority.HIGH, task.priority)
            assertEquals(listOf("iş"), task.tags)

            // Model kullanıcının tarihini aldı
            assertTrue(model.requests.single().systemPrompt.contains("2026-12-03"))

            // Başlık ilk mesajdan oluştu, iki mesaj kaydedildi
            val list = json.decodeFromString<List<Conversation>>(client.get("/conversations") { bearerAuth(token) }.bodyAsText())
            assertEquals("Yarın rapor yazmam lazım, önemli", list.single().title)
            assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), client.messages(token, conversation.id).map { it.role })
        }
    }

    @Test
    fun `onceki mesajlar modele gecmis olarak gonderilir`() {
        val model = ScriptedModel { "Tamam" }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            val conversation = client.createConversation(token)

            client.send(token, conversation.id, "ilk")
            client.send(token, conversation.id, "ikinci")

            assertEquals(emptyList(), model.requests[0].history)
            assertEquals(
                listOf(ChatTurn(MessageRole.USER, "ilk"), ChatTurn(MessageRole.ASSISTANT, "Tamam")),
                model.requests[1].history,
            )
            assertEquals("ikinci", model.requests[1].userMessage)
        }
    }

    @Test
    fun `asistan gorevi tamamlar ve alanlarini temizler`() {
        val model = ScriptedModel { request ->
            val taskId = request.toolbox.execute("list_tasks", emptyMap())
                .let { (it["tasks"] as List<*>).first() as Map<*, *> }["id"]
            val result = request.toolbox.execute(
                "update_task",
                mapOf("task_id" to (taskId as Int).toDouble(), "done" to true, "clear" to listOf("due_date")),
            )
            assertNull(result["error"])
            "Tamamlandı olarak işaretledim."
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            client.postJson("/tasks", """{"title":"Fatura öde","dueDate":"2026-12-05","note":"elektrik"}""", token)
            val conversation = client.createConversation(token)

            val body = json.decodeFromString<SendMessageResponse>(client.send(token, conversation.id, "faturayı ödedim").bodyAsText())
            assertTrue(body.tasksChanged)

            val task = client.tasks(token).single()
            assertTrue(task.done)
            assertNull(task.dueDate)
            assertEquals("elektrik", task.note) // gönderilmeyen alan değişmez
        }
    }

    @Test
    fun `arac hatalari modele hata olarak doner, istek dusmez`() {
        lateinit var results: List<Map<String, Any?>>
        val model = ScriptedModel { request ->
            results = listOf(
                request.toolbox.execute("create_task", mapOf("title" to "  ")),
                request.toolbox.execute("create_task", mapOf("title" to "x", "priority" to "ACIL")),
                request.toolbox.execute("update_task", mapOf("task_id" to 999_999)),
                request.toolbox.execute("propose_delete_tasks", mapOf("task_ids" to listOf(999_999))),
                request.toolbox.execute("olmayan_arac", emptyMap()),
            )
            "Bir sorun oldu."
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            val conversation = client.createConversation(token)

            val response = client.send(token, conversation.id, "dene")
            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(results.all { it["error"] is String }, "Hepsi hata dönmeli: $results")
            assertEquals(emptyList(), client.tasks(token))
            assertNull(json.decodeFromString<SendMessageResponse>(response.bodyAsText()).reply.action)
        }
    }

    @Test
    fun `silme onaylanmadan yapilmaz, onaylaninca silinir`() {
        val model = ScriptedModel { request ->
            val ids = (request.toolbox.execute("list_tasks", emptyMap())["tasks"] as List<*>)
                .map { (it as Map<*, *>)["id"] }
            request.toolbox.execute("propose_delete_tasks", mapOf("task_ids" to ids))
            "Bu iki görevi silmemi onaylıyor musun?"
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            client.postJson("/tasks", """{"title":"Bir"}""", token)
            client.postJson("/tasks", """{"title":"İki"}""", token)
            val conversation = client.createConversation(token)

            val body = json.decodeFromString<SendMessageResponse>(client.send(token, conversation.id, "hepsini sil").bodyAsText())
            val action = assertNotNull(body.reply.action)
            assertEquals(ActionType.DELETE_TASKS, action.type)
            assertEquals(ActionStatus.PENDING, action.status)
            assertEquals(listOf("Bir", "İki"), action.tasks.map { it.title })
            assertEquals(false, body.tasksChanged)
            assertEquals(2, client.tasks(token).size) // henüz silinmedi

            val confirmPath = "/conversations/${conversation.id}/messages/${body.reply.id}/confirm"
            val confirm = client.post(confirmPath) { bearerAuth(token) }
            assertEquals(HttpStatusCode.OK, confirm.status)
            val result = json.decodeFromString<ActionResponse>(confirm.bodyAsText())
            assertEquals(ActionStatus.CONFIRMED, result.message.action?.status)
            assertTrue(result.tasksChanged)
            assertEquals(emptyList(), client.tasks(token))

            // İkinci kez onaylanamaz, vazgeçilemez
            assertEquals(HttpStatusCode.Conflict, client.post(confirmPath) { bearerAuth(token) }.status)
            assertEquals(
                HttpStatusCode.Conflict,
                client.post("/conversations/${conversation.id}/messages/${body.reply.id}/cancel") { bearerAuth(token) }.status,
            )
        }
    }

    @Test
    fun `vazgecilen silme yapilmaz ve model bunu gecmiste gorur`() {
        val model = ScriptedModel { request ->
            if (request.userMessage == "sil") {
                val id = ((request.toolbox.execute("list_tasks", emptyMap())["tasks"] as List<*>).first() as Map<*, *>)["id"]
                request.toolbox.execute("propose_delete_tasks", mapOf("task_ids" to listOf(id)))
                "Onaylıyor musun?"
            } else "Peki."
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            client.postJson("/tasks", """{"title":"Kalsın"}""", token)
            val conversation = client.createConversation(token)

            val reply = json.decodeFromString<SendMessageResponse>(client.send(token, conversation.id, "sil").bodyAsText()).reply
            val cancel = client.post("/conversations/${conversation.id}/messages/${reply.id}/cancel") { bearerAuth(token) }
            assertEquals(HttpStatusCode.OK, cancel.status)
            assertEquals(ActionStatus.CANCELLED, json.decodeFromString<ActionResponse>(cancel.bodyAsText()).message.action?.status)
            assertEquals(listOf("Kalsın"), client.tasks(token).map { it.title })

            client.send(token, conversation.id, "tamam")
            val lastAssistantTurn = model.requests.last().history.last()
            assertTrue(lastAssistantTurn.text.contains("vazgeçti"), lastAssistantTurn.text)
        }
    }

    @Test
    fun `baska kullanicinin onerisi onaylanamaz`() {
        val model = ScriptedModel { request ->
            val id = ((request.toolbox.execute("list_tasks", emptyMap())["tasks"] as List<*>).first() as Map<*, *>)["id"]
            request.toolbox.execute("propose_delete_tasks", mapOf("task_ids" to listOf(id)))
            "Onaylıyor musun?"
        }

        yaverTestApplication(model) {
            val owner = client.registerAndLogin()
            val other = client.registerAndLogin()
            client.postJson("/tasks", """{"title":"Benim"}""", owner)
            val conversation = client.createConversation(owner)
            val reply = json.decodeFromString<SendMessageResponse>(client.send(owner, conversation.id, "sil").bodyAsText()).reply

            val response = client.post("/conversations/${conversation.id}/messages/${reply.id}/confirm") { bearerAuth(other) }
            assertEquals(HttpStatusCode.NotFound, response.status)
            assertEquals(1, client.tasks(owner).size)
        }
    }

    @Test
    fun `asistana ulasilamazsa 503 doner ve mesaj kaydedilmez`() = yaverTestApplication {
        val token = client.registerAndLogin()
        val conversation = client.createConversation(token)

        val response = client.send(token, conversation.id, "merhaba")
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertTrue(response.bodyAsText().contains("error"))
        assertEquals(emptyList(), client.messages(token, conversation.id))
    }

    @Test
    fun `bos mesaj ve gecersiz tarih reddedilir`() = yaverTestApplication(ScriptedModel { "x" }) {
        val token = client.registerAndLogin()
        val conversation = client.createConversation(token)

        assertEquals(HttpStatusCode.BadRequest, client.send(token, conversation.id, "   ").status)
        assertEquals(HttpStatusCode.BadRequest, client.send(token, conversation.id, "selam", today = "03.12.2026").status)
    }

    @Test
    fun `model degisiklikten sonra hata verirse yapilanlar kaydedilir ve kullaniciya soylenir`() {
        val model = ScriptedModel { request ->
            request.toolbox.execute("create_task", mapOf("title" to "Sunum hazırla"))
            val id = ((request.toolbox.execute("list_tasks", emptyMap())["tasks"] as List<*>)
                .first { (it as Map<*, *>)["title"] == "Eski" } as Map<*, *>)["id"]
            request.toolbox.execute("propose_delete_tasks", mapOf("task_ids" to listOf(id)))
            throw AssistantUnavailableException("Asistan şu an çok yoğun, biraz sonra tekrar dener misin?")
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            client.postJson("/tasks", """{"title":"Eski"}""", token)
            val conversation = client.createConversation(token)

            val response = client.send(token, conversation.id, "sunum ekle, eskiyi sil")
            assertEquals(HttpStatusCode.OK, response.status)
            val body = json.decodeFromString<SendMessageResponse>(response.bodyAsText())

            assertTrue(body.tasksChanged)
            assertTrue(body.reply.content.contains("\"Sunum hazırla\" görevi eklendi"), body.reply.content)
            assertTrue(body.reply.content.contains("çok yoğun"), body.reply.content)
            assertEquals(ActionStatus.PENDING, body.reply.action?.status)
            assertEquals(2, client.messages(token, conversation.id).size)
        }
    }

    @Test
    fun `model hicbir sey degistirmeden hata verirse 503 doner`() {
        val model = ScriptedModel { request ->
            request.toolbox.execute("list_tasks", emptyMap())
            throw AssistantUnavailableException("Asistana şu an ulaşılamıyor")
        }

        yaverTestApplication(model) {
            val token = client.registerAndLogin()
            val conversation = client.createConversation(token)

            assertEquals(HttpStatusCode.ServiceUnavailable, client.send(token, conversation.id, "görevlerim ne").status)
            assertEquals(emptyList(), client.messages(token, conversation.id))
        }
    }
}
