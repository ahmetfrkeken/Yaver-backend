package com.ekenahmetfaruk.auth

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.OffsetDateTime
import java.util.Base64

/** Tablo yapısı V6 migration'ında tanımlı. */
object RefreshTokens : Table("refresh_tokens") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val tokenHash = varchar("token_hash", 64)
    val expiresAt = timestampWithTimeZone("expires_at")
    val revokedAt = timestampWithTimeZone("revoked_at").nullable()
    val createdAt = timestampWithTimeZone("created_at")

    override val primaryKey = PrimaryKey(id)
}

sealed interface RotateResult {
    data class Success(val userId: Int, val refreshToken: String) : RotateResult

    /** Bilinmeyen, süresi dolmuş veya çıkış yapılmış token. */
    data object Invalid : RotateResult

    /** Daha önce kullanılmış (iptal edilmiş) token tekrar geldi: kullanıcının tüm oturumları kapatıldı. */
    data object Reused : RotateResult
}

/**
 * Refresh token'lar: uzun ömürlü, opak (JWT değil), veritabanında sadece hash'i duran token'lar.
 * Her cihazın girişi ayrı bir token zinciridir; bir cihazdan çıkış diğerlerini etkilemez.
 */
class RefreshTokenRepository(private val ttl: Duration) {

    private val random = SecureRandom()

    /** Yeni bir oturum açar ve token'ı döner. Bu kullanıcının süresi geçmiş eski satırlarını da temizler. */
    fun issue(userId: Int): String = transaction {
        RefreshTokens.deleteWhere { (RefreshTokens.userId eq userId) and (RefreshTokens.expiresAt less OffsetDateTime.now()) }
        insertNew(userId)
    }

    /**
     * Token'ı kullanıp yerine yenisini verir. Eski token iptal edilir ama silinmez:
     * tekrar gelirse çalınmış demektir (gerçek sahibi ya da çalan, ikisinden biri eskisini kullanıyor).
     * Satır kilitlenir (FOR UPDATE), aynı token'la aynı anda gelen iki istekten sadece biri yenileyebilir.
     */
    fun rotate(refreshToken: String): RotateResult = transaction {
        val row = RefreshTokens.selectAll()
            .where { RefreshTokens.tokenHash eq hash(refreshToken) }
            .forUpdate()
            .singleOrNull()
            ?: return@transaction RotateResult.Invalid

        val userId = row[RefreshTokens.userId]
        val now = OffsetDateTime.now()

        if (row[RefreshTokens.revokedAt] != null) {
            revokeAllInternal(userId, now)
            return@transaction RotateResult.Reused
        }
        if (row[RefreshTokens.expiresAt] < now) return@transaction RotateResult.Invalid

        RefreshTokens.update({ RefreshTokens.id eq row[RefreshTokens.id] }) {
            it[revokedAt] = now
        }
        RotateResult.Success(userId, insertNew(userId))
    }

    /** Çıkış: bu cihazın token'ını siler. Bilinmeyen token sessizce yok sayılır. */
    fun delete(refreshToken: String): Unit = transaction {
        RefreshTokens.deleteWhere { RefreshTokens.tokenHash eq hash(refreshToken) }
    }

    /** Kullanıcının tüm cihazlardaki oturumlarını kapatır. */
    fun revokeAll(userId: Int): Unit = transaction { revokeAllInternal(userId, OffsetDateTime.now()) }

    private fun revokeAllInternal(userId: Int, now: OffsetDateTime) {
        RefreshTokens.update({ (RefreshTokens.userId eq userId) and RefreshTokens.revokedAt.isNull() }) {
            it[revokedAt] = now
        }
    }

    private fun insertNew(userId: Int): String {
        val token = newToken()
        RefreshTokens.insert {
            it[RefreshTokens.userId] = userId
            it[tokenHash] = hash(token)
            it[expiresAt] = OffsetDateTime.now().plus(ttl)
        }
        return token
    }

    /** 256 bit rastgele değer, URL'de de sorun çıkarmayan base64url. */
    private fun newToken(): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        /** Token zaten yüksek entropili, düz SHA-256 yeterli (şifre gibi yavaş hash gerekmez). */
        fun hash(token: String): String =
            MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
