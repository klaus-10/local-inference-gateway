package io.github.klaus10.localinferencegateway.application.port.in;

import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.domain.InferenceStreamChunk;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface InferenceUseCase {
    Mono<InferenceResult> message(Inference inference);

    Flux<InferenceStreamChunk> messageStream(Inference inference);
}
