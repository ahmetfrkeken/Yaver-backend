package com.ekenahmetfaruk.auth

import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(val email: String, val password: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class UserResponse(val id: Int, val email: String)

@Serializable
data class LoginResponse(val token: String, val user: UserResponse)

/** Hesap silme onayı: kullanıcı şifresini tekrar girer. */
@Serializable
data class DeleteAccountRequest(val password: String)
