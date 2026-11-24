package io.github.klaus10.localinferencegateway.application.port.in;

import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import reactor.core.publisher.Mono;

public interface InferenceUseCase {
    Mono<InferenceResult> message(Inference inference);
}
