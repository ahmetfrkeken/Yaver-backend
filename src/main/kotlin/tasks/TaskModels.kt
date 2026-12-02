package com.ekenahmetfaruk.tasks

import kotlinx.serialization.Serializable

/** tasks.title kolonunun uzunluğu (V1__init.sql) */
const val MAX_TITLE_LENGTH = 255

@Serializable
data class Task(val id: Int, val title: String, val done: Boolean)

@Serializable
data class NewTask(val title: String)

@Serializable
data class UpdateTask(val title: String? = null, val done: Boolean? = null)

/**
 * Başlık geçerliyse null, değilse kullanıcıya gösterilecek hata mesajını döner.
 * Hem POST hem PATCH aynı kuralı kullanır (ileride asistan araçları da).
 */
fun titleError(title: String): String? = when {
    title.isBlank() -> "Başlık boş olamaz"
    title.trim().length > MAX_TITLE_LENGTH -> "Başlık en fazla $MAX_TITLE_LENGTH karakter olabilir"
    else -> null
}
