package com.eventhub.user.web;

import com.eventhub.user.profile.UserProfileNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduit nos exceptions métier en réponses HTTP au format standard "Problem Details" (RFC 9457) :
 * {"type": ..., "title": "Not Found", "status": 404, "detail": "..."}.
 * Les erreurs de validation (@Valid) utilisent déjà ce format grâce à
 * spring.mvc.problemdetails.enabled=true dans application.yml.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(UserProfileNotFoundException.class)
    ProblemDetail handleNotFound(UserProfileNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }
}
