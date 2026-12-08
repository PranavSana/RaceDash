package com.sana.racedash.community

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.communityResult

internal class FanPagination<T>(initial: T) {
    var page by mutableStateOf(initial)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    suspend fun loadMore(next: suspend (T) -> T) {
        if (busy) return
        busy = true
        error = null
        try {
            communityResult { next(page) }
                .onSuccess { page = it }
                .onFailure { error = socialError(it) }
        } finally {
            busy = false
        }
    }
}

@Composable
internal fun <T> rememberFanPagination(account: AccountState, loaded: CommunityLoad<T>): FanPagination<T>? =
    remember(account.uid, account.blocked, loaded) { (loaded as? CommunityLoad.Ready)?.value?.let(::FanPagination) }

@Composable
internal fun FanLoadMore(label: String, pagination: FanPagination<*>, onClick: () -> Unit) {
    Column {
        pagination.error?.let { message ->
            Text(
                message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error
            )
        }
        TextButton(onClick = onClick, enabled = !pagination.busy, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (pagination.busy) "Loading…" else label)
        }
    }
}
