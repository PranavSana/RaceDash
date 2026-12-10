package com.sana.racedash.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.sana.racedash.community.COMMUNITY_REGION
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await

data class PrivateCommunityAccount(
    val termsVersion: String = "", val guidelinesVersion: String = "",
    val suspended: Boolean = false, val deleting: Boolean = false,
    val blocked: Map<String, String> = emptyMap(), val exists: Boolean = false
)

class CommunitySafetyRepository {
    private val store = FirebaseFirestore.getInstance()
    private val functions = FirebaseFunctions.getInstance(COMMUNITY_REGION)
    fun accountFlow(uid: String) = combine(
        callbackFlow<kotlin.Result<PrivateCommunityAccount>> {
            val registration = store.collection("communityAccounts").document(uid).addSnapshotListener { d, error ->
                if (error != null) trySend(kotlin.Result.failure(error))
                else if (d != null) trySend(kotlin.Result.success(PrivateCommunityAccount(
                    d.getString("termsVersion").orEmpty(), d.getString("guidelinesVersion").orEmpty(),
                    d.getBoolean("suspended") == true, d.getBoolean("deleting") == true, exists = d.exists())))
            }
            awaitClose { registration.remove() }
        },
        callbackFlow<kotlin.Result<Map<String, String>>> {
            val registration = store.collection("communityAccounts").document(uid).collection("blocks").addSnapshotListener { d, error ->
                if (error != null) trySend(kotlin.Result.failure(error))
                else if (d != null) trySend(kotlin.Result.success(d.documents.associate { it.id to it.getString("username").orEmpty() }))
            }
            awaitClose { registration.remove() }
        }
    ) { account, blocks -> account.fold(
        onSuccess = { value -> blocks.map { value.copy(blocked = it) } },
        onFailure = { kotlin.Result.failure(it) }
    ) }

    suspend fun accept(termsVersion: String, guidelinesVersion: String) {
        functions.getHttpsCallable("acceptCommunityTerms").call(mapOf("termsVersion" to termsVersion, "guidelinesVersion" to guidelinesVersion)).await()
    }
    suspend fun action(fields: Map<String, Any>) {
        functions.getHttpsCallable(if (fields["targetType"] == "list") "writeFanSocial" else "communitySafety")
            .call(fields).await()
    }
    suspend fun deleteAccount() { functions.getHttpsCallable("deleteRaceDashAccount").call(mapOf("confirm" to true)).await() }
}
