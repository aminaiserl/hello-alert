package com.amina.helloAlert.shared.api

import org.slf4j.MDC
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import java.util.UUID

/** Stable error body for every API failure. */
data class ApiError(
    val code: String,
    val message: String,
    val correlationId: String,
) {
    companion object {
        fun response(
            status: HttpStatus,
            code: String,
            message: String,
        ): ResponseEntity<ApiError> = ResponseEntity.status(status).body(ApiError(code, message, currentCorrelationId()))

        fun currentCorrelationId(): String = MDC.get(CorrelationIdFilter.MDC_KEY) ?: UUID.randomUUID().toString()
    }
}
