package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.deadletter.DeadLetterAlreadyReplayedException;
import dev.oranegonzales.settlivo.deadletter.DeadLetterNotFoundException;
import dev.oranegonzales.settlivo.domain.ConcurrentSagaUpdateException;
import dev.oranegonzales.settlivo.domain.InvalidSagaTransitionException;
import dev.oranegonzales.settlivo.domain.SagaNotFoundException;
import dev.oranegonzales.settlivo.idempotency.IdempotencyConflictException;
import dev.oranegonzales.settlivo.support.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(SagaNotFoundException.class)
    ResponseEntity<ProblemDetail> handleNotFound(
            SagaNotFoundException exception,
            HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "Saga not found", exception.getMessage(), request, Map.of());
    }

    @ExceptionHandler(DeadLetterNotFoundException.class)
    ResponseEntity<ProblemDetail> handleDeadLetterNotFound(
            DeadLetterNotFoundException exception,
            HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "Dead letter not found", exception.getMessage(), request, Map.of());
    }

    @ExceptionHandler({
        InvalidSagaTransitionException.class,
        ConcurrentSagaUpdateException.class,
        DeadLetterAlreadyReplayedException.class
    })
    ResponseEntity<ProblemDetail> handleStateConflict(Exception exception, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "State conflict", exception.getMessage(), request, Map.of());
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    ResponseEntity<ProblemDetail> handleConflict(
            IdempotencyConflictException exception,
            HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "Idempotency conflict", exception.getMessage(), request, Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> handleBodyValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return problem(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                "One or more request fields are invalid",
                request,
                Map.of("errors", errors));
    }

    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class})
    ResponseEntity<ProblemDetail> handleMethodValidation(Exception exception, HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                "A path, query, or header value is invalid",
                request,
                Map.of());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ProblemDetail> handleMissingHeader(
            MissingRequestHeaderException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Missing required header",
                "%s is required".formatted(exception.getHeaderName()),
                request,
                Map.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> handleUnreadableBody(HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Malformed request body",
                "The request body must be valid JSON using the documented field types",
                request,
                Map.of());
    }

    private ResponseEntity<ProblemDetail> problem(
            HttpStatus status,
            String title,
            String detail,
            HttpServletRequest request,
            Map<String, Object> properties) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
        properties.forEach(problem::setProperty);
        return ResponseEntity.status(status).body(problem);
    }
}
