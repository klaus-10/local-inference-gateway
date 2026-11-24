package io.github.klaus10.localinferencegateway.application.service;

import io.github.klaus10.localinferencegateway.application.port.in.InferenceUseCase;
import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.domain.InferenceStreamChunk;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class InferenceService implements InferenceUseCase {

    private final OllamaLLMAdapter ollamaLLMAdapter;

    public InferenceService(OllamaLLMAdapter ollamaLLMAdapter) {
        this.ollamaLLMAdapter = ollamaLLMAdapter;
    }

    @Override
    public Mono<InferenceResult> message(Inference inference) {
        return ollamaLLMAdapter.message(inference);
    }

    @Override
    public Flux<InferenceStreamChunk> messageStream(Inference inference) {
        return ollamaLLMAdapter.messageStream(inference);
    }
}
