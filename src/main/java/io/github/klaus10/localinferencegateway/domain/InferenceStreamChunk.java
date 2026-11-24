package io.github.klaus10.localinferencegateway.domain;

public record InferenceStreamChunk(String content, String finishReason) {
    public boolean completed() {
        return finishReason != null;
    }
}
