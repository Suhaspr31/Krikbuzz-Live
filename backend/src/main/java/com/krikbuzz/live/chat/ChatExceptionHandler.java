package com.krikbuzz.live.chat;

import com.krikbuzz.live.match.MatchScoringService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ChatExceptionHandler {
    @ExceptionHandler(ChatExceptions.InvalidMessage.class)
    ProblemDetail invalid(ChatExceptions.InvalidMessage error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }

    @ExceptionHandler(ChatExceptions.RejectedMessage.class)
    ProblemDetail rejected(ChatExceptions.RejectedMessage error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, error.getMessage());
    }

    @ExceptionHandler(ChatExceptions.ModerationUnavailable.class)
    ResponseEntity<ProblemDetail> moderationUnavailable(ChatExceptions.ModerationUnavailable error) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, error.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(error.retryAfterSeconds())).body(detail);
    }

    @ExceptionHandler(ChatExceptions.RateLimited.class)
    ResponseEntity<ProblemDetail> rateLimited(ChatExceptions.RateLimited error) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, error.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(error.retryAfterSeconds())).body(detail);
    }

    @ExceptionHandler(MatchScoringService.MatchNotFoundException.class)
    ProblemDetail notFound(MatchScoringService.MatchNotFoundException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, error.getMessage());
    }
}
