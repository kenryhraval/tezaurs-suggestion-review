package lv.tezaurs.tip.common.error;

import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(SenseModelException.class)
    ResponseEntity<ApiError> modelUnavailable(SenseModelException exception) {
        return error(HttpStatus.BAD_GATEWAY, exception.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ApiError> notFound(NotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<ApiError> conflict(ConflictException exception) {
        return error(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ApiError> concurrentUpdate() {
        return error(HttpStatus.CONFLICT, "Dati pa šo laiku ir mainījušies. Pārlādējiet lapu un mēģiniet vēlreiz.");
    }

    @ExceptionHandler(CorpusUnavailableException.class)
    ResponseEntity<ApiError> corpusUnavailable(CorpusUnavailableException exception) {
        return error(HttpStatus.BAD_GATEWAY, exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> validation() {
        return error(HttpStatus.BAD_REQUEST, "Pārbaudiet ievadītos datus.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> unreadable() {
        return error(HttpStatus.BAD_REQUEST, "Pieprasījuma dati nav derīgi.");
    }

    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class,
            ServletRequestBindingException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> invalidParameters() {
        return error(HttpStatus.BAD_REQUEST, "Pārbaudiet pieprasījuma parametrus un obligātās galvenes.");
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiError(message));
    }
}
