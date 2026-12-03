package com.ekenahmetfaruk.tasks

import com.ekenahmetfaruk.validationError
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Kolon uzunlukları migration'larla aynı (V1, V3) */
const val MAX_TITLE_LENGTH = 255
const val MAX_NOTE_LENGTH = 1000
const val MAX_TAG_LENGTH = 30
const val MAX_TAGS_PER_TASK = 10

private val WHITESPACE_REGEX = Regex("\\s+")

@Serializable
enum class Priority { LOW, NORMAL, HIGH }

/**
 * dueDate: "2026-12-31" (saatsiz gün)
 * createdAt / updatedAt: UTC ISO-8601, ör. "2026-12-02T16:45:00.123456Z"
 */
@Serializable
data class Task(
    val id: Int,
    val title: String,
    val done: Boolean,
    val note: String?,
    val dueDate: String?,
    val priority: Priority,
    val categoryId: Int?,
    val tags: List<String>,
    val createdAt: String,
    val updatedAt: String,
)

/**
 * POST /tasks (yeni görev) ve PUT /tasks/{id} (görevi formdan düzenleme) gövdesi.
 * PUT'ta gönderilmeyen alan boşaltılır (ör. note gönderilmezse not silinir); done değişmez.
 */
@Serializable
data class TaskInput(
    val title: String,
    val note: String? = null,
    val dueDate: String? = null,
    val priority: Priority = Priority.NORMAL,
    val categoryId: Int? = null,
    val tags: List<String> = emptyList(),
)

/** PATCH /tasks/{id}: listeden hızlı işlemler (tamamlandı yap, yeniden adlandır). */
@Serializable
data class UpdateTask(val title: String? = null, val done: Boolean? = null)

/** Doğrulanmış ve temizlenmiş görev girdisi. Repository sadece bunu kabul eder. */
data class ValidTaskInput(
    val title: String,
    val note: String?,
    val dueDate: LocalDate?,
    val priority: Priority,
    val categoryId: Int?,
    val tags: List<String>,
)

/** Kurallara uymuyorsa ValidationException fırlatır. Kategorinin kullanıcıya ait olduğu route'ta kontrol edilir. */
fun TaskInput.validate() = ValidTaskInput(
    title = validateTitle(title),
    note = validateNote(note),
    dueDate = parseDueDate(dueDate),
    priority = priority,
    categoryId = categoryId,
    tags = normalizeTags(tags),
)

/** Başlığı trim edip döner. Hem POST/PUT hem PATCH aynı kuralı kullanır. */
fun validateTitle(title: String): String {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) validationError("Başlık boş olamaz")
    if (trimmed.length > MAX_TITLE_LENGTH) validationError("Başlık en fazla $MAX_TITLE_LENGTH karakter olabilir")
    return trimmed
}

/** Boş not null'a çevrilir. */
private fun validateNote(note: String?): String? {
    val trimmed = note?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.length > MAX_NOTE_LENGTH) validationError("Not en fazla $MAX_NOTE_LENGTH karakter olabilir")
    return trimmed
}

private fun parseDueDate(dueDate: String?): LocalDate? {
    if (dueDate.isNullOrBlank()) return null
    return try {
        LocalDate.parse(dueDate.trim())
    } catch (_: DateTimeParseException) {
        validationError("Tarih YYYY-AA-GG biçiminde olmalı")
    }
}

/**
 * "#acil", " Acil " ve "acil" aynı etiket sayılır; ilk yazıldığı hali korunur.
 * Boş etiketler atlanır.
 */
fun normalizeTags(raw: List<String>): List<String> {
    val result = mutableListOf<String>()
    for (value in raw) {
        val name = value.trim().removePrefix("#").trim().replace(WHITESPACE_REGEX, " ")
        if (name.isEmpty()) continue
        if (name.length > MAX_TAG_LENGTH) validationError("Etiket en fazla $MAX_TAG_LENGTH karakter olabilir")
        if (result.none { it.equals(name, ignoreCase = true) }) result += name
    }
    if (result.size > MAX_TAGS_PER_TASK) validationError("Bir göreve en fazla $MAX_TAGS_PER_TASK etiket eklenebilir")
    return result
}
