package io.github.barista9409.meishi

import io.github.barista9409.meishi.sync.GitHub
import io.github.barista9409.meishi.sync.SyncPlan
import io.github.barista9409.meishi.sync.SyncPlan.Action
import io.github.barista9409.meishi.sync.SyncPlan.Known
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncPlanTest {
    private val k = Known("a", 100)

    @Test fun firstTime() {
        assertEquals(Action.PUSH, SyncPlan.decide(null, 100, null))   // 端末だけにある
        assertEquals(Action.PULL, SyncPlan.decide("a", null, null))   // GitHub だけにある（Claude が足した）
        assertEquals(Action.BOTH, SyncPlan.decide("a", 100, null))    // 両方にある → 新しいほう
    }

    @Test fun oneSideChanged() {
        assertEquals(Action.NONE, SyncPlan.decide("a", 100, k))
        assertEquals(Action.PULL, SyncPlan.decide("b", 100, k))       // GitHub で直された
        assertEquals(Action.PUSH, SyncPlan.decide("a", 200, k))       // 端末で直した
        assertEquals(Action.BOTH, SyncPlan.decide("b", 200, k))
    }

    @Test fun deletions() {
        assertEquals(Action.DELETE_LOCAL, SyncPlan.decide(null, 100, k))  // GitHub で消された
        assertEquals(Action.PUSH, SyncPlan.decide(null, 200, k))          // 消されたが端末で直していた → 残す
        assertEquals(Action.DELETE_REMOTE, SyncPlan.decide("a", null, k)) // 端末で消した
        assertEquals(Action.PULL, SyncPlan.decide("b", null, k))          // 端末で消したが GitHub で直されていた → 残す
        assertEquals(Action.FORGET, SyncPlan.decide(null, null, k))
    }

    @Test fun newerWins() {
        assertEquals(Action.PULL, SyncPlan.resolve(100, 200))
        assertEquals(Action.PUSH, SyncPlan.resolve(200, 100))
        assertEquals(Action.NONE, SyncPlan.resolve(100, 100))
    }

    @Test fun blobShaMatchesGit() {
        // `printf 'hello\n' | git hash-object --stdin`
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitHub.blobSha("hello\n".toByteArray()))
    }
}
