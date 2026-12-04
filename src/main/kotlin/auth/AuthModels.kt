package com.ekenahmetfaruk.auth

import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(val email: String, val password: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class UserResponse(val id: Int, val email: String)

/** [token] kısa ömürlü access token, [refreshToken] onu yenilemek için. */
@Serializable
data class LoginResponse(val token: String, val refreshToken: String, val user: UserResponse)

/** Yenileme ve çıkış istekleri. */
@Serializable
data class RefreshRequest(val refreshToken: String)

/** Yenilemede yeni çift döner; eski refresh token artık geçersizdir. */
@Serializable
data class TokenResponse(val token: String, val refreshToken: String)

/** Hesap silme onayı: kullanıcı şifresini tekrar girer. */
@Serializable
data class DeleteAccountRequest(val password: String)
