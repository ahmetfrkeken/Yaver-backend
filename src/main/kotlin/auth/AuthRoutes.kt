package com.ekenahmetfaruk.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import com.ekenahmetfaruk.ErrorResponse
import com.ekenahmetfaruk.JwtConfig
import com.ekenahmetfaruk.userId
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

private const val MIN_PASSWORD_LENGTH = 8
private const val BCRYPT_COST = 12

fun Route.authRoutes(jwtConfig: JwtConfig, userRepository: UserRepository) {
    route("/auth") {
        post("/register") {
            val request = call.receive<RegisterRequest>()
            val email = request.email.trim().lowercase()

            if (!email.contains("@") || request.password.length < MIN_PASSWORD_LENGTH) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse("Geçerli E-posta ve en az 8 karakterli şifre giriniz")
                )
                return@post
            }

            if (userRepository.findByEmail(email) != null) {
                call.respond(HttpStatusCode.Conflict, ErrorResponse("Bu e-posta zaten kayıtlı"))
                return@post
            }

            val hash = BCrypt.withDefaults().hashToString(BCRYPT_COST, request.password.toCharArray())
            val user = userRepository.create(email, hash)
            call.respond(HttpStatusCode.Created, user)
        }

        post("/login") {
            val request = call.receive<LoginRequest>()
            val email = request.email.trim().lowercase()

            val found = userRepository.findByEmail(email)
            val passwordOk = found != null && BCrypt.verifyer().verify(
                request.password.toCharArray(), found.passwordHash
            ).verified

            if (found == null || !passwordOk) {
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("E-posta veya şifre yanlış"))
                return@post
            }

            val token = jwtConfig.createToken(found.id)
            call.respond(LoginResponse(token, UserResponse(found.id, found.email)))
        }

        authenticate("auth-jwt") {
            /**
             * Hesabı ve tüm verisini kalıcı olarak siler. Şifre tekrar istenir.
             * Yanlış şifre 403 döner (401 değil): uygulama token'lı istekte 401 görünce oturumu kapatıyor.
             */
            post("/delete-account") {
                val request = call.receive<DeleteAccountRequest>()
                val user = userRepository.findRecordById(call.userId())
                if (user == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Kullanıcı bulunamadı"))
                    return@post
                }

                val passwordOk = BCrypt.verifyer().verify(request.password.toCharArray(), user.passwordHash).verified
                if (!passwordOk) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Şifre yanlış"))
                    return@post
                }

                userRepository.delete(user.id)
                call.respond(HttpStatusCode.NoContent)
            }

            get("/me") {
                val me = userRepository.findById(call.userId())

                if (me == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Kullanıcı bulunamadı"))
                } else {
                    call.respond(me)
                }
            }
        }
    }
}
