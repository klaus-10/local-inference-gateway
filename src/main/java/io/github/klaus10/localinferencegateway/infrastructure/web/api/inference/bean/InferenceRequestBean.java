package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record InferenceRequestBean(@NotBlank String model,
                                   @NotNull @Valid InputInferenceRequesteBean input,
                                   @NotNull Boolean stream) {
    // Reject JSON coercion (for example, "false" as a boolean or 12 as content).
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static InferenceRequestBean fromJson(JsonNode json) {
        JsonNode model = json.path("model");
        JsonNode input = json.path("input");
        JsonNode role = input.path("role");
        JsonNode content = input.path("content");
        JsonNode stream = json.path("stream");
        if (!json.isObject() || !model.isString() || !input.isObject()
                || !role.isString() || !content.isString() || !stream.isBoolean()) {
            throw new IllegalArgumentException("Request fields are missing or invalid.");
        }
        return new InferenceRequestBean(model.stringValue(),
                new InputInferenceRequesteBean(role.stringValue(), content.stringValue()),
                stream.booleanValue());
    }
}
