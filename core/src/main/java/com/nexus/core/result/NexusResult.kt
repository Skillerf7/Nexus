package com.nexus.core.result

/**
 * Einheitlicher Result-Typ für alle NEXUS-Operationen.
 * Vermeidet Exceptions als Kontrollfluss und macht Fehler explizit.
 */
sealed class NexusResult<out T> {
    data class Success<T>(val data: T) : NexusResult<T>()
    data class Error(
        val message: String,
        val cause: Throwable? = null,
        val code: String? = null
    ) : NexusResult<Nothing>()
    data object Loading : NexusResult<Nothing>()

    val isSuccess: Boolean get() = this is Success
    val isError: Boolean get() = this is Error
    val isLoading: Boolean get() = this is Loading

    fun getOrNull(): T? = (this as? Success)?.data

    inline fun onSuccess(action: (T) -> Unit): NexusResult<T> {
        if (this is Success) action(data)
        return this
    }

    inline fun onError(action: (Error) -> Unit): NexusResult<T> {
        if (this is Error) action(this)
        return this
    }

    companion object {
        fun <T> success(data: T): NexusResult<T> = Success(data)
        fun error(message: String, cause: Throwable? = null, code: String? = null): NexusResult<Nothing> =
            Error(message, cause, code)
    }
}
