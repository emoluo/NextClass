package dev.nextclass.app

import dev.nextclass.app.domain.QuickEntryParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class QuickEntryTest {
    @Test fun parsesNaturalChineseEntry() {
        val r = QuickEntryParser.parse("明天 20:00 复习高数 2小时", LocalDate.of(2026, 1, 1))!!
        assertEquals(LocalDate.of(2026, 1, 2), r.date)
        assertEquals("复习高数", r.title)
        assertEquals(22, r.end!!.hour)
        assertEquals("学习", r.category)
    }
}
