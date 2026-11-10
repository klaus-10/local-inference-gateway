package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

import io.github.klaus10.localinferencegateway.application.port.out.ProviderFailure;
import org.junit.jupiter.api.Test;
import reactor.core.Exceptions;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AIOllamaLLMAdapterTest {

    @Test
    void message_shouldEmitOneDeterministicResultAndComplete() {
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter();

        StepVerifier.create(adapter.message("prompt"))
                .expectNext("Result")
                .verifyComplete();
    }

    @Test
    void message_shouldDeferProviderCallAndForwardInputUnchanged() {
        AtomicReference<String> received = new AtomicReference<>();
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(input -> {
            received.set(input);
            return Mono.just("Result");
        });

        Mono<String> result = adapter.message("  prompt with spaces  ");
        assertNull(received.get());

        StepVerifier.create(result).expectNext("Result").verifyComplete();
        assertEquals("  prompt with spaces  ", received.get());
    }

    @Test
    void message_shouldTranslateKnownProviderFailureAndPreserveCause() {
        OllamaProviderException cause = new OllamaProviderException("Ollama rejected the call");
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(
                input -> Mono.defer(() -> Mono.error(cause)));

        StepVerifier.create(adapter.message("prompt"))
                .expectErrorSatisfies(error -> {
                    assertInstanceOf(ProviderFailure.class, error);
                    assertEquals("Provider call failed", error.getMessage());
                    assertSame(cause, error.getCause());
                })
                .verify();
    }

    @Test
    void message_shouldTranslateUnexpectedFailureUsingGenericFallback() {
        IllegalStateException cause = new IllegalStateException("unexpected provider failure");
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(
                input -> Mono.defer(() -> Mono.error(cause)));

        StepVerifier.create(adapter.message("prompt"))
                .expectErrorSatisfies(error -> {
                    assertInstanceOf(ProviderFailure.class, error);
                    assertSame(cause, error.getCause());
                })
                .verify();
    }

    @Test
    void message_shouldPassNeutralFailureThroughWithoutWrappingAgain() {
        RuntimeException cause = new RuntimeException("original provider failure");
        ProviderFailure failure = new ProviderFailure(cause);
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(input -> Mono.error(failure));

        StepVerifier.create(adapter.message("prompt"))
                .expectErrorSatisfies(error -> {
                    assertSame(failure, error);
                    assertSame(cause, error.getCause());
                })
                .verify();
    }

    @Test
    void message_shouldPreserveCancellationExceptionIdentity() {
        CancellationException cancellation = new CancellationException("cancelled");
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(input -> Mono.error(cancellation));

        StepVerifier.create(adapter.message("prompt"))
                .expectErrorSatisfies(error -> assertSame(cancellation, error))
                .verify();
    }

    @Test
    void message_shouldPreserveReactorCancellationTokenIdentity() {
        RuntimeException cancellation = Exceptions.failWithCancel();
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(input -> Mono.error(cancellation));

        StepVerifier.create(adapter.message("prompt"))
                .expectErrorSatisfies(error -> assertSame(cancellation, error))
                .verify();
    }

    @Test
    void message_shouldPropagateSubscriberCancellationToProvider() {
        AtomicBoolean cancelled = new AtomicBoolean();
        AIOllamaLLMAdapter adapter = new AIOllamaLLMAdapter(
                input -> Mono.<String>never().doOnCancel(() -> cancelled.set(true)));

        StepVerifier.create(adapter.message("prompt"))
                .thenCancel()
                .verify();

        assertTrue(cancelled.get());
    }
}
