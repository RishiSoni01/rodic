package com.rodic.site;

import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Stable user-facing errors without depending on servlet error-dispatch authentication. */
@RestControllerAdvice
class ApiErrors {
  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<ProblemDetail> rejected(ResponseStatusException error) {
    var body =
        ProblemDetail.forStatusAndDetail(
            error.getStatusCode(),
            error.getReason() == null ? "Request could not be accepted" : error.getReason());
    return ResponseEntity.status(error.getStatusCode()).body(body);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> invalidJson(HttpMessageNotReadableException error) {
    return ResponseEntity.badRequest()
        .body(
            ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "The request contains missing or invalid fields."));
  }
}
