package com.ekenahmetfaruk.auth

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/** Tablo yapısı Flyway migration'larında (db/migration) tanımlı, burası sadece Kotlin karşılığı. */
object Users : Table("users") {
    val id = integer("id").autoIncrement()
    val email = varchar("email", 255).uniqueIndex()
    val passwordHash = varchar("passwordHash", 100)

    override val primaryKey = PrimaryKey(id)
}

/** Şifre hash'i dahil kullanıcı kaydı. Sadece backend içinde kullanılır, cevap olarak dönmez. */
data class UserRecord(val id: Int, val email: String, val passwordHash: String)

class UserRepository {

    fun findByEmail(email: String): UserRecord? = transaction {
        Users.selectAll()
            .where { Users.email eq email }
            .map { it.toUserRecord() }
            .singleOrNull()
    }

    fun findById(id: Int): UserResponse? = transaction {
        Users.selectAll()
            .where { Users.id eq id }
            .map { UserResponse(it[Users.id], it[Users.email]) }
            .singleOrNull()
    }

    fun findRecordById(id: Int): UserRecord? = transaction {
        Users.selectAll()
            .where { Users.id eq id }
            .map { it.toUserRecord() }
            .singleOrNull()
    }

    fun exists(id: Int): Boolean = transaction {
        Users.selectAll().where { Users.id eq id }.limit(1).any()
    }

    /**
     * Kullanıcıyı ve tüm verisini siler. Görevler, kategoriler, etiketler ve sohbetler
     * veritabanında ON DELETE CASCADE ile birlikte gider (V3, V4, V5 migration'ları).
     */
    fun delete(id: Int): Boolean = transaction {
        Users.deleteWhere { Users.id eq id } > 0
    }

    fun create(email: String, passwordHash: String): UserResponse = transaction {
        val newId = Users.insert {
            it[Users.email] = email
            it[Users.passwordHash] = passwordHash
        } get Users.id
        UserResponse(newId, email)
    }
}

private fun ResultRow.toUserRecord() = UserRecord(
    id = this[Users.id],
    email = this[Users.email],
    passwordHash = this[Users.passwordHash],
)
