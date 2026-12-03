package com.amina.helloAlert.shared.api

/**
 * Application-layer failures shared by all modules. They carry a stable machine-readable [code];
 * [GlobalExceptionHandler] maps each subtype to an HTTP status. Modules may subclass these
 * (e.g. `class AlertNotFound(id: UUID) : NotFound("ALERT_NOT_FOUND", "...")`).
 */
sealed class ApplicationException(
    val code: String,
    message: String,
) : RuntimeException(message)

/** 400: request is syntactically fine but violates validation rules. */
open class ValidationFailed(
    code: String = "VALIDATION_FAILED",
    message: String,
) : ApplicationException(code, message)

/** 403: authenticated but not allowed. */
open class Forbidden(
    code: String = "FORBIDDEN",
    message: String = "You are not allowed to perform this operation",
) : ApplicationException(code, message)

/** 404: resource does not exist or is not visible to the caller. */
open class NotFound(
    code: String = "NOT_FOUND",
    message: String,
) : ApplicationException(code, message)

/** 409: state conflict, duplicate, or illegal state transition. */
open class Conflict(
    code: String = "CONFLICT",
    message: String,
) : ApplicationException(code, message)

/** 503: an external dependency (e.g. the LLM provider) is unavailable or not configured. */
open class DependencyUnavailable(
    code: String = "DEPENDENCY_UNAVAILABLE",
    message: String,
) : ApplicationException(code, message)
