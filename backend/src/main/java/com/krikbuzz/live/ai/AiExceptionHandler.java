package com.krikbuzz.live.ai;

import com.krikbuzz.live.match.MatchScoringService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class AiExceptionHandler {
    @ExceptionHandler(AiExceptions.InvalidQuestion.class)
    ProblemDetail invalid(AiExceptions.InvalidQuestion error) { return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage()); }
    @ExceptionHandler(MatchScoringService.MatchNotFoundException.class)
    ProblemDetail missing(MatchScoringService.MatchNotFoundException error) { return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, error.getMessage()); }
    @ExceptionHandler(AiExceptions.AskRateLimited.class)
    ResponseEntity<ProblemDetail> limited(AiExceptions.AskRateLimited error) {
        var body = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, error.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, Long.toString(error.retryAfter())).body(body);
    }
}
