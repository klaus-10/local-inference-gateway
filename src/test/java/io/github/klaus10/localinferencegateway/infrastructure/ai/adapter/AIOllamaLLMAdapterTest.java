package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

import com.sun.net.httpserver.HttpServer;
import io.github.klaus10.localinferencegateway.application.port.out.InvalidProviderResponse;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderError;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderUnavailable;
import io.github.klaus10.localinferencegateway.application.port.out.ProviderFailure;
import io.github.klaus10.localinferencegateway.application.service.InferenceService;
import io.github.klaus10.localinferencegateway.domain.Inference;
import io.github.klaus10.localinferencegateway.domain.InferenceResult;
import io.github.klaus10.localinferencegateway.domain.Message;
import io.github.klaus10.localinferencegateway.infrastructure.ai.config.OllamaProperties;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.InferenceController;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.InferenceCreateDelegate;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.InferenceErrorHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;
import reactor.core.Exceptions;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class AIOllamaLLMAdapterTest {
    private HttpServer server;
    private AIOllamaLLMAdapter adapter;
    private OllamaProperties properties;
    private final LinkedBlockingQueue<RecordedRequest> requests = new LinkedBlockingQueue<>();
    private volatile String responseBody = """
            {"message":{"role":"assistant","content":"Hello."},"done":true,"done_reason":"stop"}
            """;
    private volatile int responseStatus = 200;
    private volatile String responseContentType = "application/json";

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(new RecordedRequest(exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(), exchange.getRequestHeaders().getFirst("Content-Type"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", responseContentType);
            exchange.sendResponseHeaders(responseStatus, bytes.length == 0 ? -1 : bytes.length);
            try (var output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        properties = new OllamaProperties(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                Map.of("local-cheap", "qwen3:0.6b"));
        adapter = new AIOllamaLLMAdapter(WebClient.builder(), properties);
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldPostNativeChatToConfiguredServerAndReturnNeutralResult() throws Exception {
        var result = adapter.message(new Inference("local-cheap", new Message("user", "  Say hello.  "), false));
        assertTrue(requests.isEmpty(), "Constructing the publisher must not send a request");

        StepVerifier.create(result).expectNext(new InferenceResult("Hello.", "stop"))
                .expectComplete().verify(Duration.ofSeconds(5));

        RecordedRequest request = requests.poll(5, TimeUnit.SECONDS);
        assertNotNull(request);
        assertEquals("POST", request.method());
        assertEquals("/api/chat", request.path());
        assertTrue(request.contentType().startsWith("application/json"));
        var json = JsonMapper.builder().build().readTree(request.body());
        assertEquals(JsonMapper.builder().build().readTree("""
                {"model":"qwen3:0.6b","messages":[{"role":"user","content":"  Say hello.  "}],"stream":false}
                """), json);
        assertTrue(requests.isEmpty(), "There must be no duplicate call or retry");
    }

    private record RecordedRequest(String method, String path, String contentType, String body) {
    }

    @ParameterizedTest
    @CsvSource({"stop,stop", "length,length", "provider-specific-reason,other"})
    void shouldNormalizeFinishReason(String providerReason, String expected) {
        responseBody = """
                {"message":{"role":"assistant","content":"Hello."},"done":true,"done_reason":"%s"}
                """.formatted(providerReason);

        StepVerifier.create(adapter.message(new Inference("local-cheap", new Message("user", "prompt"), false)))
                .expectNext(new InferenceResult("Hello.", expected))
                .expectComplete().verify(Duration.ofSeconds(5));
    }

    @Test
    void shouldClassifyUnreachableProviderAndPreserveCause() {
        server.stop(0);
        server = null;

        StepVerifier.create(adapter.message(input()))
                .expectErrorSatisfies(error -> {
                    assertInstanceOf(ProviderUnavailable.class, error);
                    assertInstanceOf(WebClientRequestException.class, error.getCause());
                }).verify(Duration.ofSeconds(5));
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 500})
    void shouldClassifyEveryNonSuccessStatusAsProviderError(int status) {
        responseStatus = status;
        responseBody = "private provider body with qwen3:0.6b and prompt";

        StepVerifier.create(adapter.message(input()))
                .expectErrorSatisfies(error -> {
                    assertInstanceOf(ProviderError.class, error);
                    var cause = assertInstanceOf(WebClientResponseException.class, error.getCause());
                    assertEquals(status, cause.getStatusCode().value());
                }).verify(Duration.ofSeconds(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "{", "null", "{}", "[]",
            "{\"message\":null,\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"user\",\"content\":\"Hello.\"},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"content\":\"Hello.\"},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\"},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":null},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"\"},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"  \"},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":12},\"done\":true,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello.\"},\"done\":false,\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello.\"},\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello.\"},\"done\":\"true\",\"done_reason\":\"stop\"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello.\"},\"done\":true}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello.\"},\"done\":true,\"done_reason\":\" \"}",
            "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello.\"},\"done\":true,\"done_reason\":12}"
    })
    void shouldRejectMalformedOrInvalidSuccessBody(String body) {
        responseBody = body;
        StepVerifier.create(adapter.message(input()))
                .expectError(InvalidProviderResponse.class).verify(Duration.ofSeconds(5));
    }

    @Test
    void shouldRejectUndecodableSuccessMediaType() {
        responseContentType = "text/plain";
        StepVerifier.create(adapter.message(input()))
                .expectError(InvalidProviderResponse.class).verify(Duration.ofSeconds(5));
    }

    private Inference input() {
        return new Inference("local-cheap", new Message("user", "prompt"), false);
    }

    @Test
    void shouldExposeStableProviderErrorWithoutLeakingProviderDetails() {
        responseStatus = 500;
        responseBody = "secret provider body http://localhost:11434 qwen3:0.6b prompt";
        assertPublicProblem(post("local-cheap", false), 502, "PROVIDER_ERROR", "Bad Gateway",
                "The inference provider returned an error.");
    }

    @Test
    void shouldExposeStableUnavailableError() {
        server.stop(0);
        server = null;
        assertPublicProblem(post("local-cheap", false), 503, "PROVIDER_UNAVAILABLE", "Service Unavailable",
                "The inference provider is unavailable.");
    }

    @Test
    void shouldExposeStableInvalidResponseError() {
        responseBody = "private invalid JSON";
        assertPublicProblem(post("local-cheap", false), 502, "INVALID_PROVIDER_RESPONSE", "Bad Gateway",
                "The inference provider returned an invalid response.");
    }

    @Test
    void shouldUseConfiguredAliasAndPropagateFinishReasonThroughPublicEndpoint() throws Exception {
        properties = new OllamaProperties(properties.baseUrl(), Map.of("custom-profile", "configured-model"));
        adapter = new AIOllamaLLMAdapter(WebClient.builder(), properties);
        responseBody = """
                {"message":{"role":"assistant","content":"Hello."},"done":true,"done_reason":"length",
                 "model":"configured-model","created_at":"2026-11-13T00:00:00Z","eval_count":1}
                """;

        post("custom-profile", false).expectStatus().isOk().expectBody()
                .jsonPath("$.model").isEqualTo("custom-profile")
                .jsonPath("$.output.content").isEqualTo("Hello.")
                .jsonPath("$.finishReason").isEqualTo("length");
        RecordedRequest request = requests.poll(5, TimeUnit.SECONDS);
        assertNotNull(request);
        assertEquals("configured-model", JsonMapper.builder().build().readTree(request.body()).path("model").stringValue());
    }

    @ParameterizedTest
    @CsvSource({"unknown-model,false,404,UNKNOWN_MODEL", "local-cheap,true,422,STREAMING_NOT_SUPPORTED",
            "unknown-model,true,422,STREAMING_NOT_SUPPORTED"})
    void shouldRejectUnsupportedRequestsBeforeOutboundCall(String model, boolean stream, int status, String code) {
        post(model, stream).expectStatus().isEqualTo(status).expectBody().jsonPath("$.code").isEqualTo(code);
        assertTrue(requests.isEmpty());
    }

    @ParameterizedTest
    @MethodSource("passthroughFailures")
    void shouldPreserveNeutralAndCancellationErrorIdentity(Throwable original) {
        AIOllamaLLMAdapter failing = new AIOllamaLLMAdapter(WebClient.builder()
                .exchangeFunction(request -> Mono.error(original)), properties);
        StepVerifier.create(failing.message(input())).expectErrorSatisfies(error -> assertSame(original, error))
                .verify(Duration.ofSeconds(5));
    }

    private static Stream<Throwable> passthroughFailures() {
        RuntimeException cause = new RuntimeException("original");
        return Stream.of(new ProviderFailure(cause), new ProviderUnavailable(cause), new ProviderError(cause),
                new InvalidProviderResponse(cause), new CancellationException("cancelled"), Exceptions.failWithCancel());
    }

    @Test
    void shouldPropagateActualSubscriberCancellation() {
        AtomicBoolean cancelled = new AtomicBoolean();
        AIOllamaLLMAdapter pending = new AIOllamaLLMAdapter(WebClient.builder()
                .exchangeFunction(request -> Mono.<ClientResponse>never().doOnCancel(() -> cancelled.set(true))), properties);
        StepVerifier.create(pending.message(input())).thenCancel().verify(Duration.ofSeconds(5));
        assertTrue(cancelled.get());
    }

    private WebTestClient.ResponseSpec post(String model, boolean stream) {
        WebTestClient client = WebTestClient.bindToController(new InferenceController(
                        new InferenceCreateDelegate(new InferenceService(adapter), properties)))
                .controllerAdvice(new InferenceErrorHandler()).build();
        return client.post().uri("/v1/inferences").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"model":"%s","input":{"role":"user","content":"prompt"},"stream":%s}
                        """.formatted(model, stream)).exchange();
    }

    private void assertPublicProblem(WebTestClient.ResponseSpec response, int status, String code,
                                      String title, String detail) {
        response.expectStatus().isEqualTo(status)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.type").isEqualTo("about:blank")
                .jsonPath("$.status").isEqualTo(status).jsonPath("$.code").isEqualTo(code)
                .jsonPath("$.title").isEqualTo(title).jsonPath("$.detail").isEqualTo(detail)
                .consumeWith(result -> {
                    String body = new String(result.getResponseBody(), StandardCharsets.UTF_8);
                    for (String secret : new String[]{"qwen3", "localhost", "127.0.0.1", "private", "secret", "prompt", "stackTrace", "cause"}) {
                        assertFalse(body.contains(secret), body);
                    }
                });
    }
}
