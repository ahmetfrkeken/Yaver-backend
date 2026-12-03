package com.ekenahmetfaruk.categories

import com.ekenahmetfaruk.validationError
import kotlinx.serialization.Serializable

/** categories.name kolonunun uzunluğu (V3 migration) */
const val MAX_CATEGORY_NAME_LENGTH = 50

private val COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
private val WHITESPACE_REGEX = Regex("\\s+")

@Serializable
data class Category(val id: Int, val name: String, val color: String)

/** POST ve PUT /categories gövdesi. color: "#RRGGBB" */
@Serializable
data class CategoryInput(val name: String, val color: String)

/** Adı temizler, kurallara uymuyorsa ValidationException fırlatır. */
fun CategoryInput.validate(): CategoryInput {
    val cleanName = name.trim().replace(WHITESPACE_REGEX, " ")
    if (cleanName.isEmpty()) validationError("Kategori adı boş olamaz")
    if (cleanName.length > MAX_CATEGORY_NAME_LENGTH) {
        validationError("Kategori adı en fazla $MAX_CATEGORY_NAME_LENGTH karakter olabilir")
    }
    if (!COLOR_REGEX.matches(color)) validationError("Renk #RRGGBB biçiminde olmalı")

    return CategoryInput(cleanName, color.uppercase())
}
