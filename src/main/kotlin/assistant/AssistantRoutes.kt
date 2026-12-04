package com.ekenahmetfaruk.assistant

import com.ekenahmetfaruk.categories.CategoryRepository
import com.ekenahmetfaruk.conflict
import com.ekenahmetfaruk.notFound
import com.ekenahmetfaruk.tasks.TaskRepository
import com.ekenahmetfaruk.userId
import com.ekenahmetfaruk.validationError
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/** Modele gönderilen en fazla geçmiş mesaj sayısı (token maliyetini sınırlar) */
private const val HISTORY_LIMIT = 40

/** Model yarıda kaldığında, yapılan değişiklikleri anlatan cevap */
internal fun partialReply(changes: List<String>, reason: String?): String = buildString {
    appendLine("Şunları yaptım:")
    changes.forEach { appendLine("• $it") }
    appendLine()
    append("Ama cevabımı tamamlayamadım")
    if (!reason.isNullOrBlank()) append(" (${reason.trimEnd('.', '?')})")
    append(".")
}

/** authenticate("auth-jwt") bloğunun içinde çağrılmalı. */
fun Route.assistantRoutes(
    conversationRepository: ConversationRepository,
    taskRepository: TaskRepository,
    categoryRepository: CategoryRepository,
) {

    fun ApplicationCall.conversation(): Conversation {
        val id = parameters["id"]?.toIntOrNull() ?: validationError("Geçersiz sohbet numarası")
        return conversationRepository.findById(userId(), id) ?: notFound("Sohbet bulunamadı")
    }

    /** Onay bekleyen bir silme önerisi içeren mesaj */
    fun ApplicationCall.pendingAction(): Pair<ChatMessage, MessageAction> {
        val conversation = conversation()
        val messageId = parameters["messageId"]?.toIntOrNull() ?: validationError("Geçersiz mesaj numarası")
        val message = conversationRepository.findMessage(userId(), conversation.id, messageId)
            ?: notFound("Mesaj bulunamadı")
        val action = message.action ?: validationError("Bu mesajda onay bekleyen bir işlem yok")
        if (action.status != ActionStatus.PENDING) conflict("Bu işlem zaten sonuçlandı")
        return message to action
    }

    route("/conversations") {
        get {
            call.respond(conversationRepository.findAll(call.userId()))
        }

        post {
            call.respond(HttpStatusCode.Created, conversationRepository.create(call.userId()))
        }

        route("/{id}") {
            delete {
                val conversation = call.conversation()
                conversationRepository.delete(call.userId(), conversation.id)
                call.respond(HttpStatusCode.OK)
            }

            get("/messages") {
                call.respond(conversationRepository.messages(call.conversation().id))
            }

            post("/messages") {
                val userId = call.userId()
                val conversation = call.conversation()
                val request = call.receive<SendMessageRequest>()
                val text = validateMessage(request.content)
                val today = parseToday(request.today)

                val model = call.application.attributes.getOrNull(AssistantModelKey)
                    ?: throw AssistantUnavailableException("Asistan şu an kullanılamıyor")

                val history = conversationRepository.messages(conversation.id, HISTORY_LIMIT).map { it.toTurn() }
                val toolbox = AssistantToolbox(userId, taskRepository, categoryRepository)

                val reply = try {
                    withContext(Dispatchers.IO) {
                        toPlainText(model.reply(systemPrompt(today), history, text, toolbox))
                    }
                } catch (e: AssistantUnavailableException) {
                    // Model araçlarla veriyi değiştirdikten sonra hata verdiyse, değişiklikler geri alınmaz.
                    // Hata dönmek yerine yapılanları kaydedip kullanıcıya söylüyoruz.
                    if (!toolbox.hasEffects) throw e
                    partialReply(toolbox.changes, e.message)
                }

                val (userMessage, replyMessage) =
                    conversationRepository.addExchange(conversation.id, text, reply, toolbox.deleteProposal)
                call.respond(SendMessageResponse(userMessage, replyMessage, toolbox.tasksChanged))
            }

            /** Kullanıcı onay kartında "Sil"e bastı: önerilen görevler silinir. */
            post("/messages/{messageId}/confirm") {
                val userId = call.userId()
                val (message, action) = call.pendingAction()

                // Durum değişikliği ve silme tek transaction: biri başarısız olursa ikisi de geri alınır.
                transaction {
                    if (!conversationRepository.resolveAction(message.id, ActionStatus.CONFIRMED)) {
                        conflict("Bu işlem zaten sonuçlandı")
                    }
                    // Bu arada kullanıcının kendisi sildiği görevler atlanır
                    action.tasks.forEach { taskRepository.delete(userId, it.id) }
                }

                call.respond(ActionResponse(conversationRepository.messageById(message.id), tasksChanged = true))
            }

            /** Kullanıcı onay kartında "Vazgeç"e bastı. */
            post("/messages/{messageId}/cancel") {
                val (message, _) = call.pendingAction()
                if (!conversationRepository.resolveAction(message.id, ActionStatus.CANCELLED)) {
                    conflict("Bu işlem zaten sonuçlandı")
                }
                call.respond(ActionResponse(conversationRepository.messageById(message.id), tasksChanged = false))
            }
        }
    }
}
