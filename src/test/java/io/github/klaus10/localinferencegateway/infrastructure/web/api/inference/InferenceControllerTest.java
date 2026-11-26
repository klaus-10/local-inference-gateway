package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import io.github.klaus10.localinferencegateway.application.port.out.OllamaLLMAdapter;
import io.github.klaus10.localinferencegateway.application.service.InferenceService;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import reactor.core.publisher.Mono;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InferenceControllerTest {
    private final AtomicReference<Inference> received = new AtomicReference<>();
    private final OllamaLLMAdapter provider = mock(OllamaLLMAdapter.class);
    private final WebTestClient client = WebTestClient.bindToController(
            new InferenceController(new InferenceCreateDelegate(new InferenceService(provider),
                    "local-cheap"::equals))).controllerAdvice(new InferenceErrorHandler()).build();

    InferenceControllerTest() {
        when(provider.message(any(Inference.class))).thenAnswer(invocation -> {
            received.set(invocation.getArgument(0));
            return Mono.just(new InferenceResult("Result", "stop"));
        });
    }

    @Test
    void shouldReturnCompletedInferenceFromFakeProvider() {
        client.post().uri("/v1/inferences")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"model":"local-cheap","input":{"role":"user","content":"Say hello."},"stream":false}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.id").isNotEmpty()
                .jsonPath("$.status").isEqualTo("completed")
                .jsonPath("$.model").isEqualTo("local-cheap")
                .jsonPath("$.output.role").isEqualTo("assistant")
                .jsonPath("$.output.content").isEqualTo("Result")
                .jsonPath("$.finishReason").isEqualTo("stop");
    }

    @Test
    void shouldPreserveCompleteRequestIntentIncludingWhitespace() {
        post("""
                {"model":"local-cheap","input":{"role":"user","content":"  hello  "},"stream":false}
                """).expectStatus().isOk();

        assertEquals("local-cheap", received.get().model());
        assertEquals("user", received.get().input().role());
        assertEquals("  hello  ", received.get().input().content());
        assertFalse(received.get().stream());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{", "null", "{}", "[]",
            "{\"model\":null,\"input\":{\"role\":\"user\",\"content\":\"x\"},\"stream\":false}",
            "{\"model\":\" \",\"input\":{\"role\":\"user\",\"content\":\"x\"},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":null,\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"assistant\",\"content\":\"x\"},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"content\":\"x\"},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\"},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\",\"content\":\"\"},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\",\"content\":\"  \"},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\",\"content\":12},\"stream\":false}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\",\"content\":\"x\"}}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\",\"content\":\"x\"},\"stream\":null}",
            "{\"model\":\"local-cheap\",\"input\":{\"role\":\"user\",\"content\":\"x\"},\"stream\":\"false\"}"
    })
    void shouldRejectInvalidRequestWithoutCallingApplication(String body) {
        assertProblem(post(body), 400, "Bad Request", "INVALID_REQUEST",
                "Request fields are missing or invalid.");
        assertNull(received.get());
    }

    @Test
    void shouldRejectMissingBody() {
        assertProblem(client.post().uri("/v1/inferences")
                        .contentType(MediaType.APPLICATION_JSON).exchange(),
                400, "Bad Request", "INVALID_REQUEST", "Request fields are missing or invalid.");
        assertNull(received.get());
    }

    @Test
    void shouldRejectUnknownLogicalModel() {
        assertProblem(post("""
                {"model":"unknown-model","input":{"role":"user","content":"x"},"stream":false}
                """), 404, "Not Found", "UNKNOWN_MODEL", "The requested logical model is not configured.");
        assertNull(received.get());
    }

    @Test
    void shouldRejectStreamingBeforeResolvingModel() {
        assertProblem(post("""
                {"model":"unknown-model","input":{"role":"user","content":"x"},"stream":true}
                """), 422, "Unprocessable Content", "STREAMING_NOT_SUPPORTED",
                "Streaming is not supported by this operation.");
        assertNull(received.get());
    }

    @Test
    void shouldValidateContentBeforeRejectingStreaming() {
        assertProblem(post("""
                {"model":"local-cheap","input":{"role":"user","content":" "},"stream":true}
                """), 400, "Bad Request", "INVALID_REQUEST", "Request fields are missing or invalid.");
        assertNull(received.get());
    }

    @Test
    void shouldAcceptSingleCharacterContent() {
        post("""
                {"model":"local-cheap","input":{"role":"user","content":"x"},"stream":false}
                """).expectStatus().isOk();
    }

    private WebTestClient.ResponseSpec post(String body) {
        return client.post().uri("/v1/inferences").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange();
    }

    private void assertProblem(WebTestClient.ResponseSpec response, int status,
                               String title, String code, String detail) {
        response.expectStatus().isEqualTo(status)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type").isEqualTo("about:blank")
                .jsonPath("$.status").isEqualTo(status)
                .jsonPath("$.title").isEqualTo(title)
                .jsonPath("$.detail").isEqualTo(detail)
                .jsonPath("$.code").isEqualTo(code);
    }
}
