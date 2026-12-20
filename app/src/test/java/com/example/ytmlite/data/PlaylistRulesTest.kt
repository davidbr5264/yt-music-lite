package com.example.ytmlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PlaylistRulesTest {
    @Test fun cleanNameTrimsAndCollapsesSpaces() {
        assertEquals("Road trip mix", PlaylistRules.cleanName("  Road   trip \n mix  "))
    }

    @Test fun cleanNameRejectsBlank() {
        assertNull(PlaylistRules.cleanName(""))
        assertNull(PlaylistRules.cleanName("   \t "))
    }

    @Test fun cleanNameIsShortened() {
        val name = PlaylistRules.cleanName("a".repeat(200))!!
        assertEquals(PlaylistRules.MAX_NAME_LENGTH, name.length)
    }

    @Test fun movedDownAndUp() {
        val list = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "a", "c", "d"), PlaylistRules.moved(list, 0, 1))
        assertEquals(listOf("a", "b", "d", "c"), PlaylistRules.moved(list, 3, 2))
        assertEquals(listOf("d", "a", "b", "c"), PlaylistRules.moved(list, 3, 0))
    }

    @Test fun invalidMoveReturnsTheSameList() {
        val list = listOf("a", "b")
        assertSame(list, PlaylistRules.moved(list, 0, 2))
        assertSame(list, PlaylistRules.moved(list, -1, 0))
        assertSame(list, PlaylistRules.moved(list, 1, 1))
    }
}
