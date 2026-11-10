package io.github.klaus10.localinferencegateway.application.port.in;

import io.github.klaus10.localinferencegateway.domain.Inference;
import reactor.core.publisher.Mono;

public interface InferenceUseCase {
    Mono<String> message(Inference inference);
}
