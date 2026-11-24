package io.github.klaus10.localinferencegateway.infrastructure.ai.model;

import java.util.List;

public record OllamaChatRequest(String model, List<OllamaChatMessage> messages, boolean stream) {
}
