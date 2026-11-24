package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import io.github.klaus10.localinferencegateway.application.port.in.InferenceUseCase;
import io.github.klaus10.localinferencegateway.application.port.out.ModelCatalog;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderFailure;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceStreamChunk;
import io.github.klaus10.localinferencegateway.domain.Message;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceRequestBean;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceResponseBean;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceStreamEventBean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class InferenceCreateDelegate {
    private static final Logger logger = LoggerFactory.getLogger(InferenceCreateDelegate.class);

    private final InferenceUseCase inferenceUseCase;
    private final ModelCatalog modelCatalog;

    public InferenceCreateDelegate(InferenceUseCase inferenceUseCase, ModelCatalog modelCatalog) {
        this.inferenceUseCase = inferenceUseCase;
        this.modelCatalog = modelCatalog;
    }

    private static ErrorResponseException requestError(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        return new ErrorResponseException(status, problem, null);
    }

    public Mono<InferenceResponseBean> message(InferenceRequestBean request) {
        if (request.stream()) {
            throw requestError(HttpStatus.UNPROCESSABLE_CONTENT, "STREAMING_NOT_SUPPORTED",
                    "Streaming is not supported by this operation.");
        }
        if (!modelCatalog.supports(request.model())) {
            throw requestError(HttpStatus.NOT_FOUND, "UNKNOWN_MODEL",
                    "The requested logical model is not configured.");
        }
        Inference inference = new Inference(request.model(),
                new Message(request.input().role(), request.input().content()), request.stream());
        return inferenceUseCase.message(inference)
                .map(result -> new InferenceResponseBean(UUID.randomUUID().toString(),
                        "completed", inference.model(),
                        new InferenceResponseBean.OutputMessage("assistant", result.content()),
                        result.finishReason()));
    }

    public Flux<ServerSentEvent<InferenceStreamEventBean>> messageStream(InferenceRequestBean request,
                                                                         ServerHttpResponse response) {
        if (!request.stream()) {
            throw requestError(HttpStatus.UNPROCESSABLE_CONTENT, "STREAMING_REQUIRED",
                    "This operation requires streaming.");
        }
        if (!modelCatalog.supports(request.model())) {
            throw requestError(HttpStatus.NOT_FOUND, "UNKNOWN_MODEL",
                    "The requested logical model is not configured.");
        }

        Inference inference = new Inference(request.model(),
                new Message(request.input().role(), request.input().content()), request.stream());

        return Flux.defer(() -> {
            String inferenceId = UUID.randomUUID().toString();
            return inferenceUseCase.messageStream(inference)
                    .onErrorResume(ProviderFailure.class, error -> {
                        if (!response.isCommitted()) {
                            return Flux.error(error);
                        }
                        logger.warn("Inference stream {} interrupted ({})", inferenceId,
                                error.getClass().getSimpleName());
                        return Flux.empty();
                    })
                    .concatMapIterable(chunk -> streamEvents(inferenceId, inference.model(), chunk), 1)
                    .index((sequence, event) -> ServerSentEvent.builder(event)
                            .id(inferenceId + ":" + sequence)
                            .event(event.finishReason() == null ? "delta" : "completed")
                            .build());
        });
    }

    private static List<InferenceStreamEventBean> streamEvents(String inferenceId, String model,
                                                               InferenceStreamChunk chunk) {
        List<InferenceStreamEventBean> events = new ArrayList<>(2);
        if (!chunk.content().isEmpty()) {
            events.add(new InferenceStreamEventBean(inferenceId, model, chunk.content(), null));
        }
        if (chunk.completed()) {
            events.add(new InferenceStreamEventBean(inferenceId, model, null, chunk.finishReason()));
        }
        return events;
    }
}
