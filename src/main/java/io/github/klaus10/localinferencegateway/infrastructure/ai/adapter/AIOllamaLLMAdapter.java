package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

import io.github.klaus10.localinferencegateway.application.port.out.InvalidProviderResponse;
import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderError;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderUnavailable;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.domain.InferenceStreamChunk;
import io.github.klaus10.localinferencegateway.infrastructure.ai.config.OllamaProperties;
import io.github.klaus10.localinferencegateway.infrastructure.ai.model.OllamaChatMessage;
import io.github.klaus10.localinferencegateway.infrastructure.ai.model.OllamaChatRequest;
import io.github.klaus10.localinferencegateway.infrastructure.ai.model.OllamaChatResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.codec.DecodingException;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.UnsupportedMediaTypeException;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;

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

    @Override
    public Flux<InferenceStreamChunk> messageStream(Inference input) {
        OllamaChatRequest request = new OllamaChatRequest(properties.models().get(input.model()),
                List.of(new OllamaChatMessage(input.input().role(), input.input().content())), true);

        return webClient
                .post()
                .uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_NDJSON)
                .bodyValue(request)
                .exchangeToFlux(response -> {
                    if (!response.statusCode().is2xxSuccessful()) {
                        return Flux.error(new ProviderError(new OllamaProviderException(
                                "Ollama chat returned HTTP " + response.statusCode().value())));
                    }
                    if (response.headers().contentType().filter(MediaType.APPLICATION_NDJSON::isCompatibleWith).isEmpty()) {
                        return Flux.error(new InvalidProviderResponse(
                                new IllegalStateException("Expected an NDJSON provider response")));
                    }
                    return response.bodyToFlux(JsonNode.class)
                            .mapNotNull(this::streamChunk)
                            .onErrorMap(error -> error instanceof DecodingException
                                            || error instanceof UnsupportedMediaTypeException
                                            || error instanceof DataBufferLimitException
                                            || error instanceof IllegalArgumentException,
                                    InvalidProviderResponse::new)
                            .concatWith(Mono.error(() -> new InvalidProviderResponse(
                                    new IllegalStateException("Provider stream ended before completion"))))
                            .takeUntil(InferenceStreamChunk::completed);
                })
                .onErrorMap(WebClientRequestException.class, ProviderUnavailable::new)
                .onErrorMap(IOException.class, ProviderUnavailable::new);
    }

    private InferenceStreamChunk streamChunk(JsonNode json) {
        if (json.path("error").isString()) {
            throw new ProviderError(new OllamaProviderException("Ollama reported a chat stream error"));
        }

        OllamaChatResponse response = OllamaChatResponse.fromJson(json);
        String content = response.message().content();
        if (!"assistant".equals(response.message().role())) {
            throw new IllegalArgumentException("Invalid provider stream role");
        }
        if (response.done()) {
            if (response.doneReason().isBlank()) {
                throw new IllegalArgumentException("Missing provider stream finish reason");
            }
            return new InferenceStreamChunk(content, finishReason(response.doneReason()));
        }
        if (content.isEmpty()) {
            JsonNode thinking = json.path("message").path("thinking");
            if (thinking.isString() && !thinking.stringValue().isEmpty()) {
                return null;
            }
            throw new IllegalArgumentException("Empty provider stream delta");
        }
        return new InferenceStreamChunk(content, null);
    }

    private InferenceResult completedResult(OllamaChatResponse response) {
        if (response.message() == null || !"assistant".equals(response.message().role())
                || response.message().content() == null || response.message().content().isBlank()
                || !Boolean.TRUE.equals(response.done())
                || response.doneReason() == null || response.doneReason().isBlank()) {
            throw new InvalidProviderResponse(new IllegalStateException("Invalid provider completion"));
        }
        return new InferenceResult(response.message().content(), finishReason(response.doneReason()));
    }

    private static String finishReason(String reason) {
        return switch (reason) {
            case "stop" -> "stop";
            case "length" -> "length";
            default -> "other";
        };
    }
}
