package com.ekenahmetfaruk.assistant

import com.ekenahmetfaruk.validationError
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Kolon ve istek sınırları (V4 migration) */
const val MAX_CONVERSATION_TITLE_LENGTH = 100
const val MAX_MESSAGE_LENGTH = 2000

@Serializable
enum class MessageRole { USER, ASSISTANT }

@Serializable
enum class ActionType { DELETE_TASKS }

@Serializable
enum class ActionStatus { PENDING, CONFIRMED, CANCELLED }

@Serializable
data class ActionTask(val id: Int, val title: String)

/**
 * Asistanın kullanıcı onayı isteyen önerisi (şimdilik sadece görev silme).
 * Uygulama PENDING durumunda "Sil / Vazgeç" kartı gösterir.
 */
@Serializable
data class MessageAction(
    val type: ActionType,
    val status: ActionStatus,
    val tasks: List<ActionTask>,
)

@Serializable
data class Conversation(
    val id: Int,
    val title: String,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class ChatMessage(
    val id: Int,
    val role: MessageRole,
    val content: String,
    val action: MessageAction?,
    val createdAt: String,
)

/**
 * POST /conversations/{id}/messages gövdesi.
 * today: kullanıcının cihazındaki tarih ("2026-12-03"). "Yarın" gibi ifadeler buna göre çevrilir;
 * gönderilmezse sunucunun tarihi kullanılır.
 */
@Serializable
data class SendMessageRequest(val content: String, val today: String? = null)

/**
 * tasksChanged: asistan görev ekledi/değiştirdiyse true; uygulama görev listesini yeniler.
 */
@Serializable
data class SendMessageResponse(
    val userMessage: ChatMessage,
    val reply: ChatMessage,
    val tasksChanged: Boolean,
)

/** Onay / vazgeç cevabı: güncellenmiş mesaj (kart durumu) */
@Serializable
data class ActionResponse(val message: ChatMessage, val tasksChanged: Boolean)

/** Mesajı trim eder, kurallara uymuyorsa ValidationException fırlatır. */
fun validateMessage(content: String): String {
    val trimmed = content.trim()
    if (trimmed.isEmpty()) validationError("Mesaj boş olamaz")
    if (trimmed.length > MAX_MESSAGE_LENGTH) validationError("Mesaj en fazla $MAX_MESSAGE_LENGTH karakter olabilir")
    return trimmed
}

fun parseToday(today: String?): LocalDate {
    if (today.isNullOrBlank()) return LocalDate.now()
    return try {
        LocalDate.parse(today.trim())
    } catch (_: DateTimeParseException) {
        validationError("Tarih YYYY-AA-GG biçiminde olmalı")
    }
}

/** Sohbet başlığı: ilk mesajın tek satırlık, kısaltılmış hali */
fun titleFrom(firstMessage: String): String {
    val oneLine = firstMessage.replace(Regex("\\s+"), " ").trim()
    val max = 60
    return if (oneLine.length <= max) oneLine else oneLine.take(max - 1).trimEnd() + "…"
}
