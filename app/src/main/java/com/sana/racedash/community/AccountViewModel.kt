package com.sana.racedash.community

import android.content.Context
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuthException
import com.sana.racedash.data.CommunityAuthRepository
import com.sana.racedash.data.CommunitySafetyRepository
import com.sana.racedash.data.communityError
import com.sana.racedash.data.communityResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class AccountState(
    val uid: String? = null, val username: String? = null, val loading: Boolean = true,
    val busy: Boolean = false, val error: String? = null, val message: String? = null,
    val safetyLoading: Boolean = true, val safetyError: String? = null,
    val termsVersion: String = "", val guidelinesVersion: String = "",
    val suspended: Boolean = false, val deleting: Boolean = false,
    val blocked: Map<String, String> = emptyMap(), val trackingReady: Boolean = false
) {
    val canParticipate get() = uid != null && username != null && !loading
    fun hasCurrentConsent(terms: String, guidelines: String) = canParticipate && !safetyLoading &&
        safetyError == null && !suspended && !deleting && termsVersion == terms && guidelinesVersion == guidelines
}

class AccountViewModel : ViewModel() {
    private val repository = CommunityAuthRepository()
    private val safety = CommunitySafetyRepository()
    private val mutable = MutableStateFlow(AccountState())
    val state = mutable.asStateFlow()
    private var profileJob: Job? = null
    private var safetyJob: Job? = null
    private var operation: Job? = null

    init {
        viewModelScope.launch {
            repository.uidFlow.collect { uid ->
                profileJob?.cancel(); safetyJob?.cancel()
                mutable.update { AccountState(uid = uid, loading = uid != null, busy = it.busy) }
                if (uid != null) {
                    loadProfile(uid)
                    safetyJob = launch {
                        safety.accountFlow(uid).collect { result ->
                            result.onSuccess { account -> mutable.update { it.copy(safetyLoading = false, safetyError = null,
                                termsVersion = account.termsVersion, guidelinesVersion = account.guidelinesVersion,
                                suspended = account.suspended, deleting = account.deleting, blocked = account.blocked, trackingReady = account.exists) } }
                                .onFailure { mutable.update { it.copy(safetyLoading = false, safetyError = "Couldn’t load account safety settings. Reconnect and try again.") } }
                        }
                    }
                }
            }
        }
    }

    fun reloadProfile() { state.value.uid?.let(::loadProfile) }
    private fun loadProfile(uid: String) {
        profileJob?.cancel()
        mutable.update { it.copy(loading = true, error = null) }
        profileJob = viewModelScope.launch {
            repository.accountFlow(uid).collect { result ->
                result.onSuccess { account -> mutable.update { it.copy(username = account.username, loading = false, error = null) } }
                    .onFailure { mutable.update { it.copy(loading = false, error = "Couldn’t load your username. Try again.") } }
            }
        }
    }
    fun clearMessage() { mutable.update { it.copy(error = null, message = null) } }
    fun email(email: String, password: String, create: Boolean) = perform {
        repository.email(email, password, create)
    }
    fun google(context: Context, clientId: String) {
        if (clientId.isBlank()) {
            mutable.update { it.copy(error = "Google sign-in is not configured yet. You can use email and password.") }
            return
        }
        perform { repository.google(context, clientId) }
    }
    fun reset(email: String) = perform {
        repository.reset(email)
        mutable.update { it.copy(message = "If an account uses this email, a reset link will be sent.") }
    }
    fun claim(username: String) {
        if (!Regex("[A-Za-z0-9_]{1,12}").matches(username.trim())) {
            mutable.update { it.copy(error = "Use 1–12 letters, numbers or underscores.") }
            return
        }
        perform { repository.claim(username) }
    }
    fun acceptTerms(termsVersion: String, guidelinesVersion: String) = perform { safety.accept(termsVersion, guidelinesVersion) }
    fun safetyAction(fields: Map<String, Any>) = perform {
        safety.action(fields)
        mutable.update { it.copy(message = if (fields["action"] == "report") "Report submitted privately. Thank you." else "Account preference saved.") }
    }
    fun deleteAccount(context: Context) = perform {
        safety.deleteAccount()
        // The trusted job owns cleanup once accepted; local credential cleanup must not undo that acknowledgement.
        try { repository.signOut(context) } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
        }
        mutable.update { it.copy(message = "Account deletion requested. You’re signed out while background cleanup finishes.") }
    }
    fun signOut(context: Context) = perform { repository.signOut(context) }

    private fun perform(block: suspend () -> Unit) {
        if (operation?.isActive == true) return
        operation = viewModelScope.launch {
            mutable.update { it.copy(busy = true, error = null, message = null) }
            communityResult { block() }.onFailure { error ->
                if (error !is GetCredentialCancellationException) mutable.update { it.copy(error = authError(error)) }
            }
            mutable.update { it.copy(busy = false) }
        }
    }

    private fun authError(error: Throwable) = if (error is NoCredentialException) {
        "No Google account is available on this device. Add one in Android settings, or use email."
    } else when ((error as? FirebaseAuthException)?.errorCode) {
        "ERROR_INVALID_EMAIL" -> "Enter a valid email address."
        "ERROR_WEAK_PASSWORD" -> "Choose a stronger password with at least 6 characters."
        "ERROR_EMAIL_ALREADY_IN_USE" -> "This email already has an account. Try signing in."
        "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" -> "Couldn’t sign in. Check your email and password."
        "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "Sign in using the method you originally used for this email."
        "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please try again later."
        "ERROR_OPERATION_NOT_ALLOWED" -> "This sign-in method is not available yet."
        else -> communityError(error)
    }
}
