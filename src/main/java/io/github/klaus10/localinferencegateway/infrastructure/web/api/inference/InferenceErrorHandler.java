package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ServerWebInputException;

import java.net.URI;

@RestControllerAdvice(assignableTypes = InferenceController.class)
public class InferenceErrorHandler {
    @ExceptionHandler(ServerWebInputException.class)
    public ResponseEntity<ProblemDetail> invalidRequest(ServerWebInputException error) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Request fields are missing or invalid.");
        problem.setTitle("Bad Request");
        problem.setProperty("code", "INVALID_REQUEST");
        return response(problem);
    }

    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<ProblemDetail> requestError(ErrorResponseException error) {
        return response(error.getBody());
    }

    private static ResponseEntity<ProblemDetail> response(ProblemDetail problem) {
        // Spring may omit the default type; the gateway contract makes it explicit.
        problem.setType(URI.create("about:blank"));
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
