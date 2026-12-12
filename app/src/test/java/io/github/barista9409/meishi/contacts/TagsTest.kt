package io.github.barista9409.meishi.contacts

import org.junit.Assert.assertEquals
import org.junit.Test

class TagsTest {
    @Test fun readsLastLine() {
        assertEquals(listOf("店舗", "年賀状"), Tags.of("よく行く\n#店舗 #年賀状"))
        assertEquals("よく行く", Tags.body("よく行く\n#店舗 #年賀状"))
    }

    @Test fun onlyTags() {
        assertEquals(listOf("友人"), Tags.of("#友人"))
        assertEquals("", Tags.body("#友人"))
    }

    @Test fun ignoresHashInText() {
        assertEquals(emptyList<String>(), Tags.of("色は #fff と言っていた"))
        assertEquals("色は #fff と言っていた", Tags.body("色は #fff と言っていた"))
    }

    @Test fun spacesBecomeUnderscore() {
        val n = Tags.join("メモ", listOf("家族 の繋がり", "店舗"))
        assertEquals("メモ\n#家族_の繋がり #店舗", n)
        assertEquals(listOf("家族 の繋がり", "店舗"), Tags.of(n))
    }

    @Test fun cardMarkKept() {
        val n = Tags.join("説明\n[meishi:abc]", listOf("見本"))
        assertEquals("説明\n[meishi:abc]\n#見本", n)
        assertEquals("説明\n[meishi:abc]", Tags.body(n))
    }

    @Test fun emptyTagsRemoveLine() {
        assertEquals("メモ", Tags.join(Tags.body("メモ\n#見本"), emptyList()))
    }
}
