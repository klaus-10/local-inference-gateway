package io.github.klaus10.localinferencegateway.application.port.out;

import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.domain.InferenceStreamChunk;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface OllamaLLMAdapter {
    Mono<InferenceResult> message(Inference input);

    Flux<InferenceStreamChunk> messageStream(Inference input);
}
