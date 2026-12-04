package com.ekenahmetfaruk

import com.auth0.jwt.JWT
import com.ekenahmetfaruk.auth.LoginResponse
import com.ekenahmetfaruk.auth.RefreshTokenRepository
import com.ekenahmetfaruk.auth.RefreshTokens
import com.ekenahmetfaruk.auth.TokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RefreshTokenTest {

    private val password = "testsifre123"
    private val expiredMessage = """{"error":"Oturumun süresi doldu, tekrar giriş yap"}"""

    private suspend fun HttpClient.login(email: String): LoginResponse {
        val response = postJson("/auth/login", """{"email":"$email","password":"$password"}""")
        return json.decodeFromString(response.bodyAsText())
    }

    private suspend fun HttpClient.registerAndLoginFull(email: String = uniqueEmail()): LoginResponse {
        postJson("/auth/register", """{"email":"$email","password":"$password"}""")
        return login(email)
    }

    private suspend fun HttpClient.refresh(refreshToken: String) =
        postJson("/auth/refresh", """{"refreshToken":"$refreshToken"}""")

    @Test
    fun `access token 15 dakika gecerli`() = yaverTestApplication {
        val login = client.registerAndLoginFull()
        val expiresAt = JWT.decode(login.token).expiresAtAsInstant
        val remaining = Duration.between(Instant.now(), expiresAt)
        assertTrue(remaining > Duration.ofMinutes(14) && remaining <= Duration.ofMinutes(15), "kalan: $remaining")
    }

    @Test
    fun `refresh yeni cift verir, yeni access token calisir`() = yaverTestApplication {
        val login = client.registerAndLoginFull()

        val response = client.refresh(login.refreshToken)
        assertEquals(HttpStatusCode.OK, response.status)
        val pair = json.decodeFromString<TokenResponse>(response.bodyAsText())
        assertNotEquals(login.refreshToken, pair.refreshToken)

        val me = client.get("/auth/me") { bearerAuth(pair.token) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertTrue(me.bodyAsText().contains(login.user.email))

        // Yeni refresh token da kullanılabilir (zincir devam eder)
        assertEquals(HttpStatusCode.OK, client.refresh(pair.refreshToken).status)
    }

    @Test
    fun `kullanilmis refresh token tekrar gelirse tum oturumlar kapanir`() = yaverTestApplication {
        val email = uniqueEmail()
        val phone = client.registerAndLoginFull(email)
        val tablet = client.login(email)

        val rotated = json.decodeFromString<TokenResponse>(client.refresh(phone.refreshToken).bodyAsText())

        // Eski token tekrar: çalınmış sayılır
        val reuse = client.refresh(phone.refreshToken)
        assertEquals(HttpStatusCode.Unauthorized, reuse.status)
        assertEquals(expiredMessage, reuse.bodyAsText())

        // Hem yenilenmiş token hem diğer cihazın token'ı artık geçmez
        assertEquals(HttpStatusCode.Unauthorized, client.refresh(rotated.refreshToken).status)
        assertEquals(HttpStatusCode.Unauthorized, client.refresh(tablet.refreshToken).status)

        // Tekrar giriş yapınca yeni zincir çalışır
        val again = client.login(email)
        assertEquals(HttpStatusCode.OK, client.refresh(again.refreshToken).status)
    }

    @Test
    fun `ayni token ayni anda iki kez gelirse sadece biri yeniler`() = yaverTestApplication {
        val login = client.registerAndLoginFull()

        val statuses = coroutineScope {
            List(2) { async { client.refresh(login.refreshToken).status } }.awaitAll()
        }

        assertEquals(1, statuses.count { it == HttpStatusCode.OK }, "durumlar: $statuses")
        assertEquals(1, statuses.count { it == HttpStatusCode.Unauthorized }, "durumlar: $statuses")
    }

    @Test
    fun `bilinmeyen refresh token 401 doner`() = yaverTestApplication {
        val response = client.refresh("boyle-bir-token-yok")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(expiredMessage, response.bodyAsText())
    }

    @Test
    fun `suresi dolmus refresh token 401 doner`() = yaverTestApplication {
        val login = client.registerAndLoginFull()
        transaction {
            RefreshTokens.update({ RefreshTokens.tokenHash eq RefreshTokenRepository.hash(login.refreshToken) }) {
                it[expiresAt] = OffsetDateTime.now().minusMinutes(1)
            }
        }

        assertEquals(HttpStatusCode.Unauthorized, client.refresh(login.refreshToken).status)
    }

    @Test
    fun `logout sadece o cihazin oturumunu kapatir`() = yaverTestApplication {
        val email = uniqueEmail()
        val phone = client.registerAndLoginFull(email)
        val tablet = client.login(email)

        val logout = client.postJson("/auth/logout", """{"refreshToken":"${phone.refreshToken}"}""")
        assertEquals(HttpStatusCode.NoContent, logout.status)

        assertEquals(HttpStatusCode.Unauthorized, client.refresh(phone.refreshToken).status)
        assertEquals(HttpStatusCode.OK, client.refresh(tablet.refreshToken).status)

        // Aynı token'la tekrar çıkış da sorun çıkarmaz
        val again = client.postJson("/auth/logout", """{"refreshToken":"${phone.refreshToken}"}""")
        assertEquals(HttpStatusCode.NoContent, again.status)
    }

    @Test
    fun `hesap silinince refresh token da gider`() = yaverTestApplication {
        val login = client.registerAndLoginFull()

        client.postJson("/auth/delete-account", """{"password":"$password"}""", login.token)

        assertEquals(HttpStatusCode.Unauthorized, client.refresh(login.refreshToken).status)
        val rows = transaction { RefreshTokens.selectAll().where { RefreshTokens.userId eq login.user.id }.count() }
        assertEquals(0, rows)
    }

    @Test
    fun `veritabaninda token degil hash saklanir`() = yaverTestApplication {
        val login = client.registerAndLoginFull()
        val stored = transaction {
            RefreshTokens.selectAll().where { RefreshTokens.userId eq login.user.id }.single()[RefreshTokens.tokenHash]
        }
        assertNotEquals(login.refreshToken, stored)
        assertEquals(RefreshTokenRepository.hash(login.refreshToken), stored)
    }
}
