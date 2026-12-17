package com.hisab360.app.core.utilities

import java.util.UUID

object UuidProvider {
    fun newUuid(): String = UUID.randomUUID().toString()
}

sealed class AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>()
    data class Error(val message: String, val cause: Throwable? = null) : AppResult<Nothing>()
}
