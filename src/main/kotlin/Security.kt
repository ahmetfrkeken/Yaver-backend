package com.ekenahmetfaruk

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.ekenahmetfaruk.auth.UserRepository
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import java.time.Duration
import java.time.Instant
import java.util.Date

class JwtConfig(
    secret: String,
    val issuer: String,
    val audience: String,
    val realm: String,
    val accessTokenTtl: Duration,
    val refreshTokenTtl: Duration,
) {
    private val algorithm = Algorithm.HMAC256(secret)

    val verifier = JWT.require(algorithm)
        .withIssuer(issuer)
        .withAudience(audience)
        .build()

    fun createToken(userId: Int): String = JWT.create()
        .withIssuer(issuer)
        .withAudience(audience)
        .withClaim("userId", userId)
        .withExpiresAt(Date.from(Instant.now().plus(accessTokenTtl)))
        .sign(algorithm)
}

fun Application.loadJwtConfig(): JwtConfig {
    val config = environment.config

    return  JwtConfig(
        secret = config.property("jwt.secret").getString(),
        issuer = config.property("jwt.issuer").getString(),
        audience = config.property("jwt.audience").getString(),
        realm = config.property("jwt.realm").getString(),
        accessTokenTtl = Duration.ofMinutes(config.property("jwt.accessTokenMinutes").getString().toLong()),
        refreshTokenTtl = Duration.ofDays(config.property("jwt.refreshTokenDays").getString().toLong()),
    )
}

fun Application.configureSecurity() {
    val jwtConfig = loadJwtConfig()
    val userRepository = UserRepository()

    install(Authentication) {
        jwt("auth-jwt") {
            realm = jwtConfig.realm
            verifier(jwtConfig.verifier)
            // Token imzası geçerli olsa da kullanıcı silinmiş olabilir (hesap silme): o zaman 401
            validate { credential ->
                val userId = credential.payload.getClaim("userId").asInt()
                if (userId != null && userRepository.exists(userId)) {
                    JWTPrincipal(credential.payload)
                } else null
            }
            challenge { _, _ ->
                call.respond (
                    HttpStatusCode.Unauthorized,
                    ErrorResponse("Geçersiz veya süresi dolmuş token")
                )
            }
        }
    }
}

fun ApplicationCall.userId(): Int = principal<JWTPrincipal>()?.payload?.getClaim("userId")?.asInt() ?: 0