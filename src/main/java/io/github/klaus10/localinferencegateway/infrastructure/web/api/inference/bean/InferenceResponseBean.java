package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean;

public record InferenceResponseBean(String id, String status, String model,
                                    OutputMessage output, String finishReason) {
    public record OutputMessage(String role, String content) {
    }
}
