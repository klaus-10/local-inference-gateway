package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.application.port.out.InvalidProviderResponse;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderError;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderUnavailable;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.infrastructure.ai.config.OllamaProperties;
import io.github.klaus10.localinferencegateway.infrastructure.ai.model.OllamaChatMessage;
import io.github.klaus10.localinferencegateway.infrastructure.ai.model.OllamaChatRequest;
import io.github.klaus10.localinferencegateway.infrastructure.ai.model.OllamaChatResponse;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.codec.DecodingException;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.UnsupportedMediaTypeException;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.util.List;

@Service
public class AIOllamaLLMAdapter implements OllamaLLMAdapter {

    private final WebClient webClient;
    private final OllamaProperties properties;

    public AIOllamaLLMAdapter(@Qualifier("ollamaWebClientBuilder") WebClient.Builder builder,
                            OllamaProperties properties) {
        this.webClient = builder.baseUrl(properties.baseUrl()).build();
        this.properties = properties;
    }

    @Override
    public Mono<InferenceResult> message(Inference input) {
        OllamaChatRequest request = new OllamaChatRequest(properties.models().get(input.model()),
                List.of(new OllamaChatMessage(input.input().role(), input.input().content())), false);
        return webClient
                .post()
                .uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .exchangeToMono(response -> {
                    if (!response.statusCode().is2xxSuccessful()) {
                        return response.createException()
                                .flatMap(cause -> Mono.<InferenceResult>error(new ProviderError(cause)));
                    }
                    return response.bodyToMono(OllamaChatResponse.class)
                            .onErrorMap(error -> error instanceof DecodingException
                                            || error instanceof UnsupportedMediaTypeException
                                            || error instanceof DataBufferLimitException,
                                    InvalidProviderResponse::new)
                            .switchIfEmpty(Mono.error(new InvalidProviderResponse(
                                    new IllegalStateException("Empty provider response"))))
                            .map(this::completedResult);
                })
                .onErrorMap(WebClientRequestException.class, ProviderUnavailable::new)
                .onErrorMap(IOException.class, ProviderUnavailable::new);
    }

    private InferenceResult completedResult(OllamaChatResponse response) {
        if (response.message() == null || !"assistant".equals(response.message().role())
                || response.message().content() == null || response.message().content().isBlank()
                || !Boolean.TRUE.equals(response.done())
                || response.doneReason() == null || response.doneReason().isBlank()) {
            throw new InvalidProviderResponse(new IllegalStateException("Invalid provider completion"));
        }
        String reason = switch (response.doneReason()) {
            case "stop" -> "stop";
            case "length" -> "length";
            default -> "other";
        };
        return new InferenceResult(response.message().content(), reason);
    }
}
