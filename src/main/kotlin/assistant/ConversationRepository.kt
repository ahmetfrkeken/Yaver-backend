package com.ekenahmetfaruk.assistant

import com.ekenahmetfaruk.auth.Users
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.OffsetDateTime

/** Tablo yapıları V4 migration'ında tanımlı. */
object Conversations : Table("conversations") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val title = varchar("title", MAX_CONVERSATION_TITLE_LENGTH)
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")

    override val primaryKey = PrimaryKey(id)
}

object Messages : Table("messages") {
    val id = integer("id").autoIncrement()
    val conversationId = integer("conversation_id").references(Conversations.id)
    val role = enumerationByName("role", 10, MessageRole::class)
    val content = text("content")
    val actionType = enumerationByName("action_type", 20, ActionType::class).nullable()
    val actionStatus = enumerationByName("action_status", 10, ActionStatus::class).nullable()
    val actionTasks = text("action_tasks").nullable()
    val createdAt = timestampWithTimeZone("created_at")

    override val primaryKey = PrimaryKey(id)
}

/** Yeni sohbetin başlığı; ilk mesajla değiştirilir. */
const val NEW_CONVERSATION_TITLE = "Yeni sohbet"

/**
 * Sohbet ve mesajların veritabanı işleri.
 * Sohbete erişen her fonksiyon userId alır: kullanıcı sadece kendi sohbetlerini görür.
 */
class ConversationRepository {

    fun findAll(userId: Int): List<Conversation> = transaction {
        Conversations.selectAll()
            .where { Conversations.userId eq userId }
            .orderBy(Conversations.updatedAt, SortOrder.DESC)
            .map { it.toConversation() }
    }

    fun findById(userId: Int, conversationId: Int): Conversation? = transaction {
        Conversations.selectAll()
            .where { (Conversations.id eq conversationId) and (Conversations.userId eq userId) }
            .singleOrNull()
            ?.toConversation()
    }

    fun create(userId: Int): Conversation = transaction {
        val now = OffsetDateTime.now()
        val newId = Conversations.insert {
            it[Conversations.userId] = userId
            it[title] = NEW_CONVERSATION_TITLE
            it[createdAt] = now
            it[updatedAt] = now
        } get Conversations.id
        findById(userId, newId)!!
    }

    /** Mesajlarıyla birlikte siler. Sohbet yoksa veya başka kullanıcıya aitse false döner. */
    fun delete(userId: Int, conversationId: Int): Boolean = transaction {
        Conversations.deleteWhere { (Conversations.id eq conversationId) and (Conversations.userId eq userId) } > 0
    }

    /**
     * Sohbetin mesajları, eskiden yeniye.
     * limit verilirse sadece son [limit] mesaj döner (asistana gönderilen geçmiş için).
     * Sahiplik kontrolü çağıran tarafta ([findById]) yapılır.
     */
    fun messages(conversationId: Int, limit: Int? = null): List<ChatMessage> = transaction {
        val query = Messages.selectAll()
            .where { Messages.conversationId eq conversationId }
            .orderBy(Messages.id, SortOrder.DESC)
        (if (limit != null) query.limit(limit) else query)
            .map { it.toChatMessage() }
            .reversed()
    }

    fun findMessage(userId: Int, conversationId: Int, messageId: Int): ChatMessage? = transaction {
        (Messages innerJoin Conversations).selectAll()
            .where {
                (Messages.id eq messageId) and
                    (Messages.conversationId eq conversationId) and
                    (Conversations.userId eq userId)
            }
            .singleOrNull()
            ?.toChatMessage()
    }

    /**
     * Kullanıcının mesajını ve asistanın cevabını birlikte kaydeder.
     * Asistan hata verirse hiçbiri kaydedilmez, böylece geçmişte cevapsız mesaj kalmaz.
     * Sohbetin ilk mesajıysa başlık bu mesajdan oluşturulur.
     */
    fun addExchange(
        conversationId: Int,
        userText: String,
        replyText: String,
        action: MessageAction?,
    ): Pair<ChatMessage, ChatMessage> = transaction {
        val isFirst = Messages.selectAll().where { Messages.conversationId eq conversationId }.empty()
        val now = OffsetDateTime.now()

        val userMessageId = Messages.insert {
            it[Messages.conversationId] = conversationId
            it[role] = MessageRole.USER
            it[content] = userText
            it[createdAt] = now
        } get Messages.id

        val replyId = Messages.insert {
            it[Messages.conversationId] = conversationId
            it[role] = MessageRole.ASSISTANT
            it[content] = replyText
            it[actionType] = action?.type
            it[actionStatus] = action?.status
            it[actionTasks] = action?.let { a -> Json.encodeToString(a.tasks) }
            it[createdAt] = now
        } get Messages.id

        Conversations.update({ Conversations.id eq conversationId }) {
            it[updatedAt] = now
            if (isFirst) it[title] = titleFrom(userText)
        }

        messageById(userMessageId) to messageById(replyId)
    }

    /**
     * Öneriyi sadece hâlâ PENDING ise [newStatus] yapar.
     * İki kez "Sil"e basılırsa ikincisi false alır; silme bir kez yapılır.
     */
    fun resolveAction(messageId: Int, newStatus: ActionStatus): Boolean = transaction {
        Messages.update({ (Messages.id eq messageId) and (Messages.actionStatus eq ActionStatus.PENDING) }) {
            it[actionStatus] = newStatus
        } > 0
    }

    fun messageById(messageId: Int): ChatMessage = transaction {
        Messages.selectAll().where { Messages.id eq messageId }.single().toChatMessage()
    }
}

private fun ResultRow.toConversation() = Conversation(
    id = this[Conversations.id],
    title = this[Conversations.title],
    createdAt = this[Conversations.createdAt].toInstant().toString(),
    updatedAt = this[Conversations.updatedAt].toInstant().toString(),
)

private fun ResultRow.toChatMessage(): ChatMessage {
    val type = this[Messages.actionType]
    val status = this[Messages.actionStatus]
    val action = if (type != null && status != null) {
        MessageAction(
            type = type,
            status = status,
            tasks = this[Messages.actionTasks]?.let { Json.decodeFromString<List<ActionTask>>(it) }.orEmpty(),
        )
    } else null

    return ChatMessage(
        id = this[Messages.id],
        role = this[Messages.role],
        content = this[Messages.content],
        action = action,
        createdAt = this[Messages.createdAt].toInstant().toString(),
    )
}
