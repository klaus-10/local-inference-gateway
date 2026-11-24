package io.github.klaus10.localinferencegateway.domain;

public record Inference(String model, Message input, boolean stream) {
}
