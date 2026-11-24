package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.domain.InferenceStreamChunk;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public class AIOllamaLLMAdapterStubbed implements OllamaLLMAdapter {
    @Override
    public Mono<InferenceResult> message(Inference input) {
        return Mono.just(new InferenceResult(
                "fixed mock response",
                "stop"
        ));
    }

    @Override
    public Flux<InferenceStreamChunk> messageStream(Inference input) {
        return message(input)
                .map(result -> new InferenceStreamChunk(result.content(), result.finishReason()))
                .flux();
    }
}
