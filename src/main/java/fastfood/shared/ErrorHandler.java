package fastfood.shared;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ErrorHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ErrorHandler.class);

    record ErrorMessage(String message) {}

    @ExceptionHandler(Problem.class)
    ResponseEntity<ErrorMessage> businessError(Problem error, HttpServletRequest request) {
        LOG.info("{} {} отклонён ({}): {}", request.getMethod(), request.getRequestURI(), error.status(), error.getMessage());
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
