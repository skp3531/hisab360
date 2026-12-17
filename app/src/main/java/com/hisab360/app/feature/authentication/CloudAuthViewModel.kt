package com.hisab360.app.feature.authentication

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.sync.SyncEngine
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.data.repository.LedgerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CloudAuthUiState(
    val isSignUpMode: Boolean = false,
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val statusText: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

@HiltViewModel
class CloudAuthViewModel @Inject constructor(
    private val supabase: SupabaseClient,
    private val ledgerRepository: LedgerRepository,
    private val syncEngine: SyncEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(CloudAuthUiState())
    val uiState: StateFlow<CloudAuthUiState> = _uiState.asStateFlow()

    fun setMode(isSignUp: Boolean) {
        _uiState.value = _uiState.value.copy(
            isSignUpMode = isSignUp,
            errorMessage = null,
            infoMessage = null
        )
    }

    fun onEmailChange(value: String) {
        _uiState.value = _uiState.value.copy(email = value, errorMessage = null)
    }

    fun onPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(password = value, errorMessage = null)
    }

    fun submit(onAuthenticated: () -> Unit) {
        val state = _uiState.value
        val email = state.email.trim()
        val password = state.password
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = state.copy(errorMessage = "Enter a valid email address")
            return
        }
        if (password.length < 6) {
            _uiState.value = state.copy(errorMessage = "Password must be at least 6 characters")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                errorMessage = null,
                infoMessage = null,
                statusText = if (state.isSignUpMode) "Creating account..." else "Signing in..."
            )
            val result = if (state.isSignUpMode) {
                supabase.signUp(email, password)
            } else {
                supabase.signIn(email, password)
            }

            when (result) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(statusText = "Syncing your ledger...")
                    ledgerRepository.attachAuthenticatedUser(result.data.userId, result.data.email)
                    syncEngine.syncNow()
                    _uiState.value = _uiState.value.copy(isLoading = false, statusText = "")
                    onAuthenticated()
                }
                is AppResult.Error -> {
                    val isConfirmPrompt = result.message.contains("confirm your email", ignoreCase = true)
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        statusText = "",
                        errorMessage = if (isConfirmPrompt) null else result.message,
                        infoMessage = if (isConfirmPrompt) {
                            "Account created! Check your email to confirm, then switch to Sign In."
                        } else null
                    )
                }
            }
        }
    }

    fun sendPasswordReset() {
        val email = _uiState.value.email.trim()
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = _uiState.value.copy(errorMessage = "Enter your email first to reset password")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            when (val res = supabase.sendPasswordReset(email)) {
                is AppResult.Success -> _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    infoMessage = "Password reset link sent to $email"
                )
                is AppResult.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = res.message
                )
            }
        }
    }
}
