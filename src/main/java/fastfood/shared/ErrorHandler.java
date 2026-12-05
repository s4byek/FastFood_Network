package fastfood.shared;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ErrorHandler {
    record ErrorMessage(String message) {}

    @ExceptionHandler(Problem.class)
    ResponseEntity<ErrorMessage> businessError(Problem error) {
        return ResponseEntity.status(error.status()).body(new ErrorMessage(error.getMessage()));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingRequestValueException.class,
            MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<ErrorMessage> invalidInput() {
        return ResponseEntity.badRequest().body(new ErrorMessage("Проверьте значения полей."));
    }
}
