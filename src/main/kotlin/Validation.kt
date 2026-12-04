package com.ekenahmetfaruk

/**
 * Kullanıcı girdisi kurala uymuyorsa fırlatılır.
 * StatusPages bunu 400 {"error": message} cevabına çevirir, route'larda tek tek respond yazmaya gerek kalmaz.
 */
class ValidationException(message: String) : RuntimeException(message)

/** İstenen kayıt yok veya başka kullanıcıya ait: 404 */
class NotFoundException(message: String) : RuntimeException(message)

/** İstek mevcut durumla çelişiyor (ör. zaten onaylanmış öneri): 409 */
class ConflictException(message: String) : RuntimeException(message)

fun validationError(message: String): Nothing = throw ValidationException(message)

fun notFound(message: String): Nothing = throw NotFoundException(message)

fun conflict(message: String): Nothing = throw ConflictException(message)
