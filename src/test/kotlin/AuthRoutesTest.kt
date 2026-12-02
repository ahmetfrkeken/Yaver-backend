package com.ekenahmetfaruk

import com.ekenahmetfaruk.auth.LoginResponse
import com.ekenahmetfaruk.auth.UserResponse
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class AuthRoutesTest {

    @Test
    fun `health endpoint calisiyor`() = yaverTestApplication {
        assertEquals(HttpStatusCode.OK, client.get("/health").status)
    }

    @Test
    fun `kayit, giris ve me akisi`() = yaverTestApplication {
        val email = uniqueEmail()
        val credentials = """{"email":"$email","password":"testsifre123"}"""

        val register = client.postJson("/auth/register", credentials)
        assertEquals(HttpStatusCode.Created, register.status)
        assertEquals(email, json.decodeFromString<UserResponse>(register.bodyAsText()).email)

        val login = client.postJson("/auth/login", credentials)
        assertEquals(HttpStatusCode.OK, login.status)
        val token = json.decodeFromString<LoginResponse>(login.bodyAsText()).token

        val me = client.get("/auth/me") { bearerAuth(token) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals(email, json.decodeFromString<UserResponse>(me.bodyAsText()).email)
    }

    @Test
    fun `e-posta buyuk harf ve bosluklarla da ayni kullanici sayilir`() = yaverTestApplication {
        val email = uniqueEmail()
        client.postJson("/auth/register", """{"email":"$email","password":"testsifre123"}""")

        val duplicate = client.postJson("/auth/register", """{"email":"  ${email.uppercase()} ","password":"testsifre123"}""")
        assertEquals(HttpStatusCode.Conflict, duplicate.status)

        val login = client.postJson("/auth/login", """{"email":"${email.uppercase()}","password":"testsifre123"}""")
        assertEquals(HttpStatusCode.OK, login.status)
    }

    @Test
    fun `kisa sifre reddedilir`() = yaverTestApplication {
        val response = client.postJson("/auth/register", """{"email":"${uniqueEmail()}","password":"1234567"}""")
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(
            """{"error":"Geçerli E-posta ve en az 8 karakterli şifre giriniz"}""",
            response.bodyAsText()
        )
    }

    @Test
    fun `yanlis sifre 401 doner`() = yaverTestApplication {
        val email = uniqueEmail()
        client.postJson("/auth/register", """{"email":"$email","password":"testsifre123"}""")

        val response = client.postJson("/auth/login", """{"email":"$email","password":"yanlissifre"}""")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals("""{"error":"E-posta veya şifre yanlış"}""", response.bodyAsText())
    }

    @Test
    fun `gecersiz token 401 doner`() = yaverTestApplication {
        val response = client.get("/auth/me") { bearerAuth("gecersiz.token.degeri") }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals("""{"error":"Geçersiz veya süresi dolmuş token"}""", response.bodyAsText())
    }

    @Test
    fun `bozuk JSON error formatinda doner`() = yaverTestApplication {
        val response = client.postJson("/auth/login", """{"email":""")
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("""{"error":"Geçersiz istek"}""", response.bodyAsText())
    }
}
