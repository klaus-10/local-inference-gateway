package io.github.klaus10.localinferencegateway.application.service;

import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.Message;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderFailure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InferenceServiceTest {

    @Mock
    private OllamaLLMAdapter ollamaLLMAdapter;

    @InjectMocks
    private InferenceService sut;

    @Test
    void message_shouldReturnExpectedInferenceMessage() {
        // given
        InferenceResult expected = new InferenceResult("Result", "length");
        Inference input = new Inference("local-cheap", new Message("user", "prompt"), false);
        when(ollamaLLMAdapter.message(input)).thenReturn(Mono.just(expected));

        // when & then
        StepVerifier.create(sut.message(input))
                .expectNext(expected)
                .verifyComplete();

        verify(ollamaLLMAdapter).message(input);
    }

    @Test
    void message_shouldPropagateSameNeutralFailureAndCause() {
        // given
        Inference input = new Inference("local-cheap",
                new Message("user", "  prompt with spaces  "), false);
        RuntimeException cause = new RuntimeException("provider unavailable");
        ProviderFailure failure = new ProviderFailure(cause);
        Mono<InferenceResult> providerResult = Mono.error(failure);
        when(ollamaLLMAdapter.message(input)).thenReturn(providerResult);

        // when & then
        Mono<InferenceResult> result = sut.message(input);
        assertSame(providerResult, result);
        StepVerifier.create(result)
                .expectErrorSatisfies(error -> {
                    assertSame(failure, error);
                    assertSame(cause, error.getCause());
                })
                .verify();

        verify(ollamaLLMAdapter).message(input);
    }
}
