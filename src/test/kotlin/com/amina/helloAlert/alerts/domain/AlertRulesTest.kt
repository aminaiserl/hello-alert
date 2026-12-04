package com.amina.helloAlert.alerts.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AlertRulesTest {
    @Test
    fun `alerts move forward one state at a time`() {
        assertTrue(AlertRules.canMove(AlertStatus.CREATED, AlertStatus.ACKNOWLEDGED))
        assertTrue(AlertRules.canMove(AlertStatus.ACKNOWLEDGED, AlertStatus.RESOLVED))
        assertTrue(AlertRules.canMove(AlertStatus.RESOLVED, AlertStatus.CLOSED))

        assertFalse(AlertRules.canMove(AlertStatus.CREATED, AlertStatus.RESOLVED))
        assertFalse(AlertRules.canMove(AlertStatus.CREATED, AlertStatus.CLOSED))
        assertFalse(AlertRules.canMove(AlertStatus.ACKNOWLEDGED, AlertStatus.ACKNOWLEDGED))
        assertFalse(AlertRules.canMove(AlertStatus.RESOLVED, AlertStatus.ACKNOWLEDGED))
        assertFalse(AlertRules.canMove(AlertStatus.CLOSED, AlertStatus.CREATED))
    }

    @Test
    fun `validates title, description, severity and reason`() {
        assertNull(AlertRules.titleProblem("Checkout down"))
        assertNotNull(AlertRules.titleProblem(""))
        assertNotNull(AlertRules.titleProblem("x".repeat(AlertRules.MAX_TITLE_LENGTH + 1)))
        assertNull(AlertRules.descriptionProblem(""))
        assertNotNull(AlertRules.descriptionProblem("x".repeat(AlertRules.MAX_DESCRIPTION_LENGTH + 1)))
        assertEquals(listOf(null, null, null), (1..3).map(AlertRules::severityProblem))
        assertNotNull(AlertRules.severityProblem(0))
        assertNotNull(AlertRules.severityProblem(4))
        assertNotNull(AlertRules.reasonProblem(" "))
        assertNotNull(AlertRules.reasonProblem("x".repeat(AlertRules.MAX_REASON_LENGTH + 1)))
        assertNull(AlertRules.reasonProblem("Impact is wider than reported"))
    }
}
