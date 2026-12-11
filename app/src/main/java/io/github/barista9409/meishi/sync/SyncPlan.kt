package io.github.barista9409.meishi.sync

/**
 * 名刺1枚ごとに、端末と GitHub のどちらに合わせるかを決める（通信しない部分だけ。単体テストで確かめる）
 *
 * - 前回の同期のあと片方だけ変わっていれば、変わったほうに合わせる
 * - 両方変わっていれば BOTH（更新日時の新しいほうに合わせる）
 * - 前回あったのに片方から消えていれば、もう片方も消す（消えたほうで、もう片方が変わっていなければ）
 */
object SyncPlan {
    enum class Action { NONE, PULL, PUSH, BOTH, DELETE_LOCAL, DELETE_REMOTE, FORGET }

    /** 前回の同期のときの GitHub 側の sha と、端末側の更新日時 */
    data class Known(val sha: String, val updatedAt: Long)

    fun decide(remoteSha: String?, localUpdatedAt: Long?, known: Known?): Action {
        val local = localUpdatedAt != null
        val remote = remoteSha != null
        val remoteChanged = remoteSha != known?.sha
        val localChanged = if (local) localUpdatedAt != known?.updatedAt else known != null
        return when {
            !local && !remote -> Action.FORGET
            local && !remote -> if (known == null || localChanged) Action.PUSH else Action.DELETE_LOCAL
            !local && remote -> if (known == null || remoteChanged) Action.PULL else Action.DELETE_REMOTE
            !remoteChanged && !localChanged -> Action.NONE
            remoteChanged && !localChanged -> Action.PULL
            !remoteChanged && localChanged -> Action.PUSH
            else -> Action.BOTH
        }
    }

    /** 両方変わっていたとき：新しいほう。同じなら何もしない */
    fun resolve(localUpdatedAt: Long, remoteUpdatedAt: Long): Action = when {
        remoteUpdatedAt > localUpdatedAt -> Action.PULL
        remoteUpdatedAt < localUpdatedAt -> Action.PUSH
        else -> Action.NONE
    }
}
