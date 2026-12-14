package com.geezee.api.web;

import com.fasterxml.jackson.databind.JsonMappingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ApiStatusException.class)
    ResponseEntity<ErrorResponse> status(ApiStatusException ex) {
        return ResponseEntity.status(ex.status).body(new ErrorResponse(ex.status.value(), ex.getMessage(), ex.code,
                ex.code == null ? ex.status.getReasonPhrase() : null));
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ErrorResponse> notFound(NotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(HttpStatus.NOT_FOUND.value(), ex.getMessage()));
    }

    @ExceptionHandler(BadRequestException.class)
    ResponseEntity<ErrorResponse> badRequest(BadRequestException ex) {
        return ResponseEntity.badRequest().body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException ex) {
        var field = ex.getBindingResult().getFieldError();
        var name = field == null ? "request" : field.getField().replaceFirst("^.*\\.", "").replaceFirst("\\[.*$", "");
        return badRequest(new BadRequestException("Invalid " + name));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof JsonMappingException mapping) {
            var path = mapping.getPath();
            for (int i = path.size() - 1; i >= 0; i--) {
                if (path.get(i).getFieldName() != null)
                    return badRequest(new BadRequestException("Invalid " + path.get(i).getFieldName()));
            }
        }
        throw ex; // Preserve Spring's standard response for malformed JSON or a missing body.
    }
}
