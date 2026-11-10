package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderFailure;
import org.springframework.stereotype.Service;
import reactor.core.Exceptions;
import reactor.core.publisher.Mono;

import java.util.concurrent.CancellationException;
import java.util.function.Function;

@Service
public class AIOllamaLLMAdapter implements OllamaLLMAdapter {
    private final Function<String, Mono<String>> providerCall;

    public AIOllamaLLMAdapter() {
        this(input -> Mono.just("Result"));
    }

    // Keep the fake source replaceable so the real adapter boundary can be tested.
    AIOllamaLLMAdapter(Function<String, Mono<String>> providerCall) {
        this.providerCall = providerCall;
    }

    @Override
    public Mono<String> message(String input) {
        return Mono.defer(() -> providerCall.apply(input))
                .onErrorMap(error -> !(error instanceof ProviderFailure)
                                && !(error instanceof CancellationException)
                                && !Exceptions.isCancel(error),
                        ProviderFailure::new);
    }
}
