package com.ekenahmetfaruk

import kotlinx.serialization.Serializable

/** Tüm hata cevaplarının ortak formatı: {"error": "..."} */
@Serializable
data class ErrorResponse(val error: String)
