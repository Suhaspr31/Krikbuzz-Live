package com.krikbuzz.live.auth;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;
@RestControllerAdvice
public class AuthExceptionHandler {
    @ExceptionHandler(AuthExceptions.DuplicateEmail.class)
    ProblemDetail duplicate(AuthExceptions.DuplicateEmail ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage()); detail.setTitle("Email already registered"); return detail;
    }
    @ExceptionHandler(AuthExceptions.InvalidCredentials.class)
    ProblemDetail invalidCredentials(AuthExceptions.InvalidCredentials ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage()); detail.setTitle("Authentication failed"); return detail;
    }
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ProblemDetail invalidRequest(Exception ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed"); detail.setTitle("Invalid request"); return detail;
    }
}
