package io.github.barista9409.meishi.contacts

import io.github.barista9409.meishi.contacts.ContactData.Typed
import io.github.barista9409.meishi.contacts.MirrorPlan.Ref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorPlanTest {
    private val home = "home@example.com"
    private val work = "work@example.com"
    private val folders = listOf(home, work)
    private var n = 0
    private val newId = { "new-${++n}" }

    private fun c(id: String, name: String, phone: String? = null, at: Long = 1, note: String = "") =
        ContactData(id, name = name, phones = listOfNotNull(phone?.let { Typed(it, "mobile") }), note = note, updatedAt = at)

    @Test fun copiesLooseContactToOtherAccount() {
        val a = c("a1", "見本 太郎", "09000000000")
        val out = MirrorPlan.plan(folders, emptyList(), mapOf(home to setOf("a1"), work to emptySet()), mapOf(Ref(home, "a1") to a), setOf(Ref(home, "a1")), newId)
        assertEquals(1, out.writes.size)
        val (ref, d) = out.writes[0]
        assertEquals(Ref(work, "new-1"), ref)
        assertEquals("new-1", d.id)
        assertEquals(MirrorPlan.key(a), MirrorPlan.key(d))
        assertEquals(listOf(mapOf(home to "a1", work to "new-1")), out.pairs)
    }

    @Test fun pairsSameNameAndMergesItems() {
        val a = c("a1", "見本 太郎", "09000000000", at = 1, note = "家")
        val b = c("b1", "見本　太郎", "0761234567", at = 2)
        val out = MirrorPlan.plan(folders, emptyList(), mapOf(home to setOf("a1"), work to setOf("b1")),
            mapOf(Ref(home, "a1") to a, Ref(work, "b1") to b), setOf(Ref(home, "a1"), Ref(work, "b1")), newId)
        assertEquals(listOf(mapOf(home to "a1", work to "b1")), out.pairs)
        assertEquals(2, out.writes.size)
        out.writes.forEach { (_, d) ->
            assertEquals(listOf("0761234567", "09000000000"), d.phones.map { it.value })
            assertEquals("家", d.note)
        }
    }

    @Test fun sameNameTwiceInOneAccountIsNotPaired() {
        val a1 = c("a1", "見本 花子"); val a2 = c("a2", "見本 花子", "09011112222"); val b = c("b1", "見本 花子")
        val out = MirrorPlan.plan(folders, emptyList(), mapOf(home to setOf("a1", "a2"), work to setOf("b1")),
            mapOf(Ref(home, "a1") to a1, Ref(home, "a2") to a2, Ref(work, "b1") to b), emptySet(), newId)
        // どれも組めないので、それぞれの写しを作る
        assertEquals(3, out.pairs.size)
        assertEquals(3, out.writes.size)
    }

    @Test fun changedSideIsCopied() {
        val a = c("a1", "見本 太郎", "09000000000", at = 5)
        val b = c("b1", "見本 太郎", "09099999999", at = 9)
        val pair = mapOf(home to "a1", work to "b1")
        val out = MirrorPlan.plan(folders, listOf(pair), mapOf(home to setOf("a1"), work to setOf("b1")),
            mapOf(Ref(home, "a1") to a, Ref(work, "b1") to b), setOf(Ref(home, "a1")), newId)
        // 変わったのは家のほう（更新日時が古くても、変わったほうに合わせる）
        assertEquals(listOf(Ref(work, "b1")), out.writes.map { it.first })
        assertEquals("09000000000", out.writes[0].second.phones[0].value)
        assertEquals("b1", out.writes[0].second.id)
    }

    @Test fun bothChangedNewerWins() {
        val a = c("a1", "見本 太郎", "09000000000", at = 5)
        val b = c("b1", "見本 太郎", "09099999999", at = 9)
        val out = MirrorPlan.plan(folders, listOf(mapOf(home to "a1", work to "b1")), mapOf(home to setOf("a1"), work to setOf("b1")),
            mapOf(Ref(home, "a1") to a, Ref(work, "b1") to b), setOf(Ref(home, "a1"), Ref(work, "b1")), newId)
        assertEquals(listOf(Ref(home, "a1")), out.writes.map { it.first })
        assertEquals("09099999999", out.writes[0].second.phones[0].value)
    }

    @Test fun unchangedPairNeedsNoData() {
        val out = MirrorPlan.plan(folders, listOf(mapOf(home to "a1", work to "b1")), mapOf(home to setOf("a1"), work to setOf("b1")), emptyMap(), emptySet(), newId)
        assertTrue(out.writes.isEmpty())
        assertFalse(out.more)
        assertEquals(1, out.pairs.size)
    }

    @Test fun sameContentDifferentTimeIsNotWritten() {
        val a = c("a1", "見本 太郎", "09000000000", at = 5)
        val b = c("b1", "見本 太郎", "09000000000", at = 9).copy(cardUid = "card-1")
        val out = MirrorPlan.plan(folders, listOf(mapOf(home to "a1", work to "b1")), mapOf(home to setOf("a1"), work to setOf("b1")),
            mapOf(Ref(home, "a1") to a, Ref(work, "b1") to b), setOf(Ref(work, "b1")), newId)
        assertTrue(out.writes.isEmpty())
    }

    @Test fun deletedSideDeletesPartner() {
        val out = MirrorPlan.plan(folders, listOf(mapOf(home to "a1", work to "b1")), mapOf(home to emptySet(), work to setOf("b1")), emptyMap(), emptySet(), newId)
        assertEquals(listOf(Ref(work, "b1")), out.deletes)
        assertTrue(out.pairs.isEmpty())
        assertTrue(out.writes.isEmpty())
    }

    @Test fun movedFileOnlyUnpairs() {
        // 家の a1 を仕事のフォルダへ移した：消さずに組を解き、名前で組み直す
        val a = c("a1", "見本 太郎", "09000000000", at = 5)
        val b = c("b1", "見本 太郎", "09000000000", at = 5)
        val out = MirrorPlan.plan(folders, listOf(mapOf(home to "a1", work to "b1")), mapOf(home to emptySet(), work to setOf("a1", "b1")),
            mapOf(Ref(work, "a1") to a, Ref(work, "b1") to b), emptySet(), newId)
        assertTrue(out.deletes.isEmpty())
    }

    @Test fun missingDataWaits() {
        val out = MirrorPlan.plan(folders, emptyList(), mapOf(home to setOf("a1"), work to emptySet()), emptyMap(), emptySet(), newId)
        assertTrue(out.more)
        assertTrue(out.writes.isEmpty())
    }

    @Test fun mergeKeepsNewerName() {
        val a = ContactData("a", familyName = "見本", givenName = "太郎", familyNameKana = "ミホン", updatedAt = 1)
        val b = ContactData("b", familyName = "見本", givenName = "太朗", updatedAt = 2,
            emails = listOf(Typed("Taro@Example.com", "work")))
        val m = MirrorPlan.merge(a, b.copy(emails = b.emails + Typed("taro@example.com", "home")))
        assertEquals("太朗", m.givenName)
        assertEquals("ミホン", m.familyNameKana)
        assertEquals(1, m.emails.size)
        assertEquals(2, m.updatedAt)
    }
}

class SameAddressTest {
    @Test fun sameAddressIgnoresSpacesAndWidth() {
        org.junit.Assert.assertTrue(ContactsReader.sameText("石川県見本市見本町1-2-3\n", "石川県見本市見本町１－２－３"))
        org.junit.Assert.assertFalse(ContactsReader.sameText("見本町1-2-3", "見本町1-2-4"))
    }
}

class TidyChangesTest {
    @Test fun keepsLastAndDropsMissingDeletes() {
        val out = io.github.barista9409.meishi.sync.SyncEngine.tidy(listOf(
            io.github.barista9409.meishi.sync.GitHub.Change("a.json", content = "1"),
            io.github.barista9409.meishi.sync.GitHub.Change("a.json", content = "2"),
            io.github.barista9409.meishi.sync.GitHub.Change("b.json", delete = true),
            io.github.barista9409.meishi.sync.GitHub.Change("c.json", delete = true),
        ), mapOf("c.json" to "x"))
        assertEquals(listOf("a.json:2", "c.json:null"), out.map { it.path + ":" + it.content })
    }
}

class GistTest {
    @Test fun formattingOnlyIsSame() {
        val a = ContactData("a", familyName = "見本", givenName = "太郎", phones = listOf(ContactData.Typed("090-0000-0000", "custom")),
            addresses = listOf(ContactData.Address(formatted = "見本町1-2\n", type = "home")))
        val b = a.copy(phones = listOf(ContactData.Typed("09000000000", "other")), addresses = listOf(ContactData.Address(formatted = "見本町１－２", type = "home")))
        assertEquals(ContactsPlan.gist(a), ContactsPlan.gist(b))
    }

    @Test fun realChangeDiffers() {
        val a = ContactData("a", familyName = "見本", givenName = "太郎", groups = listOf("美術"))
        assertTrue(ContactsPlan.gist(a) != ContactsPlan.gist(a.copy(familyName = "見本太郎", givenName = "")))
        assertTrue(ContactsPlan.gist(a) != ContactsPlan.gist(a.copy(groups = listOf("見本のラベル"))))
    }
}

class RevertTest {
    private val old = ContactData("a", name = "見本太郎", familyName = "見本太郎", phones = listOf(ContactData.Typed("(000000)09000000000")), groups = listOf("古いラベル"))
    private val now = ContactData("a", name = "見本 太郎", familyName = "見本", givenName = "太郎", phones = listOf(ContactData.Typed("09000000000")), groups = listOf("美術"))
    private val removed = ContactsPlan.tokens(old) - ContactsPlan.tokens(now)

    @Test fun backToOldIsRevert() {
        assertTrue(ContactsPlan.isRevert(old, now, removed))
    }

    @Test fun mixedOldIsRevert() {
        // Google がまとめたように、古い中身と今の中身が混ざっても巻き戻り
        assertTrue(ContactsPlan.isRevert(old.copy(phones = old.phones + now.phones), now, removed))
    }

    @Test fun addingBackLabelIsNotRevert() {
        // 本人が外したラベルを付け直しただけ（何も消えていない）
        assertFalse(ContactsPlan.isRevert(now.copy(groups = now.groups + "古いラベル"), now, removed))
    }

    @Test fun newEditIsNotRevert() {
        assertFalse(ContactsPlan.isRevert(now.copy(givenName = "次郎"), now, removed))
        assertFalse(ContactsPlan.isRevert(old, now, emptySet()))
    }
}
