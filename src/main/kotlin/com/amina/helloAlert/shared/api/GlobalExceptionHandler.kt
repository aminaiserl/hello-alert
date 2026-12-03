package com.amina.helloAlert.shared.api

import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(ValidationFailed::class)
    fun validation(e: ValidationFailed) = ApiError.response(HttpStatus.BAD_REQUEST, e.code, e.message.orEmpty())

    @ExceptionHandler(Forbidden::class)
    fun forbidden(e: Forbidden) = ApiError.response(HttpStatus.FORBIDDEN, e.code, e.message.orEmpty())

    @ExceptionHandler(NotFound::class)
    fun notFound(e: NotFound) = ApiError.response(HttpStatus.NOT_FOUND, e.code, e.message.orEmpty())

    @ExceptionHandler(Conflict::class)
    fun conflict(e: Conflict) = ApiError.response(HttpStatus.CONFLICT, e.code, e.message.orEmpty())

    @ExceptionHandler(DependencyUnavailable::class)
    fun unavailable(e: DependencyUnavailable) = ApiError.response(HttpStatus.SERVICE_UNAVAILABLE, e.code, e.message.orEmpty())

    @ExceptionHandler(
        HttpMessageNotReadableException::class,
        MethodArgumentNotValidException::class,
        MethodArgumentTypeMismatchException::class,
    )
    fun unreadable(e: Exception) = ApiError.response(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Request body or parameters are invalid")

    @ExceptionHandler(NoResourceFoundException::class)
    fun noResource(e: NoResourceFoundException) = ApiError.response(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found")

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception): ResponseEntity<ApiError> {
        log.error("Unhandled exception", e)
        return ApiError.response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unexpected server error")
    }
}
