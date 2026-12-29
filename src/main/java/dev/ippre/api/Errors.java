package dev.ippre.api;

import dev.ippre.authorization.Rejected;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
class Errors {
    record ErrorBody(String reason) {}

    @ExceptionHandler(Rejected.class)
    ResponseEntity<ErrorBody> rejected(Rejected error) {
        return ResponseEntity.status(error.getMessage().startsWith("UNKNOWN_") ? 404 : 409)
                .body(new ErrorBody(error.getMessage()));
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorBody> invalid() {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_REQUEST"));
    }

    @ExceptionHandler(PaymentApi.TooLarge.class)
    ResponseEntity<ErrorBody> limit() {
        return ResponseEntity.status(413).body(new ErrorBody("BODY_TOO_LARGE"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> failed(Exception failure) {
        if (failure instanceof ErrorResponse web && web.getStatusCode().is4xxClientError()) {
            return ResponseEntity.status(web.getStatusCode()).body(new ErrorBody("INVALID_REQUEST"));
        }
        return ResponseEntity.status(503).body(new ErrorBody("PROCESSING_ERROR"));
    }
}
