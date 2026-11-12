package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import io.github.klaus10.localinferencegateway.application.port.in.InferenceUseCase;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.Message;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceRequestBean;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceResponseBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Component
public class InferenceCreateDelegate {
    private static final String SUPPORTED_MODEL = "local-cheap";

    private final InferenceUseCase inferenceUseCase;

    public InferenceCreateDelegate(InferenceUseCase inferenceUseCase) {
        this.inferenceUseCase = inferenceUseCase;
    }

    public Mono<InferenceResponseBean> message(InferenceRequestBean request) {
        if (request.stream()) {
            throw requestError(HttpStatus.UNPROCESSABLE_CONTENT, "STREAMING_NOT_SUPPORTED",
                    "Streaming is not supported by this operation.");
        }
        if (!SUPPORTED_MODEL.equals(request.model())) {
            throw requestError(HttpStatus.NOT_FOUND, "UNKNOWN_MODEL",
                    "The requested logical model is not configured.");
        }
        Inference inference = new Inference(request.model(),
                new Message(request.input().role(), request.input().content()), request.stream());
        return inferenceUseCase.message(inference)
                .map(content -> new InferenceResponseBean(UUID.randomUUID().toString(),
                        "completed", inference.model(),
                        new InferenceResponseBean.OutputMessage("assistant", content),
                        "stop")); // The deterministic fake currently completes normally.
    }

    private static ErrorResponseException requestError(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        return new ErrorResponseException(status, problem, null);
    }
}
