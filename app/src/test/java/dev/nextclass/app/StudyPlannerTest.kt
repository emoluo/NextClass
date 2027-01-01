package dev.nextclass.app

import dev.nextclass.app.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class StudyPlannerTest {
    @Test fun gradeTargetCalculatesRequiredRemainingScore() {
        val target = GradeTarget("math", 90.0, 80.0, 40.0)
        assertEquals(100.0, target.requiredRemainingScore()!!, 0.001)
    }

    @Test fun reversePlanAllocatesBlocksBeforeExam() {
        val exam = Exam("e", "math", "期末", LocalDateTime.of(2026, 6, 10, 9, 0))
        val assignment = Assignment("a", "math", "章节复习", LocalDateTime.of(2026, 6, 8, 18, 0), 100)
        val windows = listOf(FreeWindow(LocalDate.of(2026, 6, 8), LocalTime.of(14, 0), LocalTime.of(17, 0)))
        val plan = StudyPlanner.reversePlan(exam, listOf(assignment), windows, 50)
        assertEquals(2, plan.size)
        assertTrue(plan.all { it.examId == "e" })
    }
}
