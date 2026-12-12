package io.github.barista9409.meishi.ui

import android.widget.Toast
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.barista9409.meishi.sync.SyncSettings
import io.github.barista9409.meishi.sync.SyncWorker
import kotlinx.coroutines.launch

/**
 * 一覧のいちばん上でさらに引き下げると、GitHub と同期する（終わるまでくるくるを出す）。
 * 同期を設定していないときは、読み直すだけ（onReload）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncPullBox(modifier: Modifier = Modifier, onReload: () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                if (!SyncSettings(ctx).configured) {
                    onReload()
                    Toast.makeText(ctx, "読み直しました（GitHub との同期は設定の「GitHub と AI」で）", Toast.LENGTH_SHORT).show()
                } else {
                    val result = SyncWorker.runAndWait(ctx)
                    onReload()
                    Toast.makeText(ctx, result ?: "同期に時間がかかっています。続きは後ろで進めます", Toast.LENGTH_SHORT).show()
                }
                refreshing = false
            }
        },
        modifier = modifier,
        content = content,
    )
}
