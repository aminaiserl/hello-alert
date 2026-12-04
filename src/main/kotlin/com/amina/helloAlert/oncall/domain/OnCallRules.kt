package com.amina.helloAlert.oncall.domain

import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/** Validation rules for on-call configuration. Problem functions return an error message, or null when valid. */
object OnCallRules {
    const val MIN_ACK_TIMEOUT_MINUTES = 1
    const val MAX_ACK_TIMEOUT_MINUTES = 60
    const val MAX_ROTATION_SIZE = 100
    val MAX_OVERRIDE_LENGTH: Duration = Duration.ofDays(90)
    val MAX_SHIFT_RANGE: Duration = Duration.ofDays(90)

    /** An IANA region id such as `Europe/Berlin` or `UTC`; fixed offsets like `+02:00` are rejected. */
    fun parseTimezone(raw: String): ZoneId? = raw.trim().takeIf { it in ZoneId.getAvailableZoneIds() }?.let(ZoneId::of)

    /** `HH:mm` (seconds are dropped). */
    fun parseHandoffTime(raw: String): LocalTime? =
        try {
            LocalTime.parse(raw.trim()).truncatedTo(ChronoUnit.MINUTES)
        } catch (_: DateTimeParseException) {
            null
        }

    fun ackTimeoutProblem(minutes: Int): String? =
        if (minutes !in MIN_ACK_TIMEOUT_MINUTES..MAX_ACK_TIMEOUT_MINUTES) {
            "The acknowledgement timeout is between $MIN_ACK_TIMEOUT_MINUTES and $MAX_ACK_TIMEOUT_MINUTES minutes"
        } else {
            null
        }
}
