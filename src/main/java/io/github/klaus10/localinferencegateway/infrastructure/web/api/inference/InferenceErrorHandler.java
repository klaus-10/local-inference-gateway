package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import io.github.klaus10.localinferencegateway.application.port.out.InvalidProviderResponse;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderFailure;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderUnavailable;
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

    @ExceptionHandler(ProviderFailure.class)
    public ResponseEntity<ProblemDetail> providerFailure(ProviderFailure error) {
        HttpStatus status;
        String code;
        String detail;
        if (error instanceof ProviderUnavailable) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            code = "PROVIDER_UNAVAILABLE";
            detail = "The inference provider is unavailable.";
        } else if (error instanceof InvalidProviderResponse) {
            status = HttpStatus.BAD_GATEWAY;
            code = "INVALID_PROVIDER_RESPONSE";
            detail = "The inference provider returned an invalid response.";
        } else {
            status = HttpStatus.BAD_GATEWAY;
            code = "PROVIDER_ERROR";
            detail = "The inference provider returned an error.";
        }
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        return response(problem);
    }

    private static ResponseEntity<ProblemDetail> response(ProblemDetail problem) {
        // Spring may omit the default type; the gateway contract makes it explicit.
        problem.setType(URI.create("about:blank"));
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
