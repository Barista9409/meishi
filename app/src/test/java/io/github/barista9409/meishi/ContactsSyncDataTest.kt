package io.github.barista9409.meishi

import io.github.barista9409.meishi.contacts.ContactData
import io.github.barista9409.meishi.contacts.ContactsPlan
import io.github.barista9409.meishi.contacts.ContactsPlan.Action
import io.github.barista9409.meishi.contacts.ContactsPlan.Dev
import io.github.barista9409.meishi.contacts.ContactsPlan.Known
import io.github.barista9409.meishi.contacts.ContactsPlan.Rem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsSyncDataTest {
    private val dev = Dev("s1", "k1", "sample@example.com")
    private val rem = Rem("s1", "sample@example.com")
    private val known = Known(5, "k1", "s1", "sample@example.com")

    @Test fun firstRunPushesDeviceAndDropsLeftovers() {
        assertEquals(Action.NONE, ContactsPlan.decide(dev, rem, null, firstRun = true))
        assertEquals(Action.PUSH, ContactsPlan.decide(dev, rem.copy(sha = "x"), null, firstRun = true))
        assertEquals(Action.PUSH, ContactsPlan.decide(dev, null, null, firstRun = true))
        assertEquals(Action.DELETE_REMOTE, ContactsPlan.decide(null, rem, null, firstRun = true))
        // 初めてでなければ、GitHub に足されたものは端末に作る
        assertEquals(Action.CREATE_LOCAL, ContactsPlan.decide(null, rem, null, firstRun = false))
    }

    @Test fun followsWhicheverSideChanged() {
        assertEquals(Action.NONE, ContactsPlan.decide(dev, rem, known, false))
        assertEquals(Action.PUSH, ContactsPlan.decide(dev.copy(key = "k2", sha = "s2"), rem, known, false))
        assertEquals(Action.PULL, ContactsPlan.decide(dev, rem.copy(sha = "s2"), known, false))
        assertEquals(Action.BOTH, ContactsPlan.decide(dev.copy(key = "k2"), rem.copy(sha = "s2"), known, false))
        // フォルダを変えた（別のアカウントへ移した）
        assertEquals(Action.PULL, ContactsPlan.decide(dev, rem.copy(folder = "端末"), known, false))
    }

    @Test fun deletions() {
        assertEquals(Action.DELETE_LOCAL, ContactsPlan.decide(dev, null, known, false))
        // 端末で直していたら消さずに送り直す
        assertEquals(Action.PUSH, ContactsPlan.decide(dev.copy(key = "k2"), null, known, false))
        assertEquals(Action.DELETE_REMOTE, ContactsPlan.decide(null, rem, known, false))
        assertEquals(Action.FORGET, ContactsPlan.decide(null, null, known, false))
    }

    @Test fun contactsFromCardsFollowTheCard() {
        val ro = dev.copy(readOnly = true)
        assertEquals(Action.PUSH, ContactsPlan.decide(ro, rem.copy(sha = "s2"), known, false))
        assertEquals(Action.PUSH, ContactsPlan.decide(ro, null, known, false))
    }

    @Test fun jsonRoundTripAndKeyIgnoresTime() {
        val d = ContactData(
            id = "abc", name = "見本 太郎", familyName = "見本", givenName = "太郎", familyNameKana = "みほん",
            organizations = listOf(ContactData.Org(company = "株式会社サンプル", title = "部長")),
            phones = listOf(ContactData.Typed("090-0000-0000", "mobile"), ContactData.Typed("03-0000-0000", "custom", "会社")),
            emails = listOf(ContactData.Typed("taro@example.com", "work")),
            groups = listOf("友人"), starred = true, updatedAt = 100,
        )
        val back = ContactData.fromJson(JSONObject(d.fileText("sample@example.com")))
        assertEquals(d, back)
        assertEquals(d.contentKey(), d.copy(updatedAt = 999).contentKey())
        assertTrue(d.fileText("x").endsWith("\n"))
    }

    @Test fun typeNames() {
        assertEquals(2 to null, ContactData.typeNumber(ContactData.PHONE_TYPES, "mobile", ""))
        // 知らない名前は自分で付けた種類になる
        assertEquals(0 to "会社", ContactData.typeNumber(ContactData.PHONE_TYPES, "会社", ""))
        assertEquals(0 to "実家", ContactData.typeNumber(ContactData.PHONE_TYPES, "custom", "実家"))
        assertEquals("custom", ContactData.typeName(ContactData.PHONE_TYPES, 0))
        assertEquals("携帯", ContactData.typeLabel("mobile", ""))
        assertEquals("実家", ContactData.typeLabel("custom", "実家"))
    }

    @Test fun vCardEscapes() {
        val v = ContactData.vCard(ContactData(id = "a", name = "見本 太郎", note = "a,b;c\nd"))
        assertTrue(v.startsWith("BEGIN:VCARD\r\nVERSION:3.0\r\n"))
        assertTrue(v.contains("NOTE:a\\,b\\;c\\nd\r\n"))
        assertTrue(v.endsWith("END:VCARD\r\n"))
    }

    @Test fun safeFileNames() {
        assertEquals("a_b_c", ContactData.safeName("a/b:c"))
    }
}
