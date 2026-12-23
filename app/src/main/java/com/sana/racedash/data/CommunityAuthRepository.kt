package com.sana.racedash.data

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.sana.racedash.community.COMMUNITY_REGION
import com.sana.racedash.community.CommunityAccount
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class CommunityAuthRepository {
    private val auth = FirebaseAuth.getInstance()
    private val store = FirebaseFirestore.getInstance()
    val uidFlow: Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }
    fun accountFlow(uid: String) = callbackFlow<kotlin.Result<CommunityAccount>> {
        val registration = store.collection("communityUsers").document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) trySend(kotlin.Result.failure(error))
            else if (snapshot != null) trySend(kotlin.Result.success(CommunityAccount(uid, snapshot.getString("username"))))
        }
        awaitClose { registration.remove() }
    }
    suspend fun email(email: String, password: String, create: Boolean) {
        if (create) auth.createUserWithEmailAndPassword(email.trim(), password).await()
        else auth.signInWithEmailAndPassword(email.trim(), password).await()
    }
    suspend fun reset(email: String) { auth.sendPasswordResetEmail(email.trim()).await() }
    suspend fun google(context: Context, webClientId: String) {
        require(webClientId.isNotBlank())
        // The option meant for an explicit button: it also offers to add an account when the phone has none.
        val option = GetSignInWithGoogleOption.Builder(webClientId).build()
        val result = CredentialManager.create(context).getCredential(context,
            GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = result.credential
        require(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }
    suspend fun claim(username: String) {
        FirebaseFunctions.getInstance(COMMUNITY_REGION).getHttpsCallable("claimCommunityUsername")
            .call(mapOf("username" to username.trim())).await()
    }
    suspend fun signOut(context: Context) {
        auth.signOut()
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }
}
