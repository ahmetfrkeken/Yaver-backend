package com.ekenahmetfaruk

/**
 * Kullanıcı girdisi kurala uymuyorsa fırlatılır.
 * StatusPages bunu 400 {"error": message} cevabına çevirir, route'larda tek tek respond yazmaya gerek kalmaz.
 */
class ValidationException(message: String) : RuntimeException(message)

fun validationError(message: String): Nothing = throw ValidationException(message)
