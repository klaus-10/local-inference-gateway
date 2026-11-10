package io.github.klaus10.localinferencegateway.application.port.out;

import reactor.core.publisher.Mono;

public interface OllamaLLMAdapter {
    Mono<String> message(String input);
}
