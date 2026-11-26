package io.github.klaus10.localinferencegateway.infrastructure.ai.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonCreator;
import tools.jackson.databind.JsonNode;

public record OllamaChatResponse(OllamaChatMessage message, Boolean done,
                                 @JsonProperty("done_reason") String doneReason) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static OllamaChatResponse fromJson(JsonNode json) {
        JsonNode message = json.path("message");
        JsonNode role = message.path("role");
        JsonNode content = message.path("content");
        JsonNode done = json.path("done");
        JsonNode reason = json.path("done_reason");
        if (!json.isObject() || !message.isObject() || !role.isString()
                || !content.isString() || !done.isBoolean()
                || (!reason.isString() && (done.booleanValue() || !reason.isMissingNode()))) {
            throw new IllegalArgumentException("Invalid provider response shape");
        }
        return new OllamaChatResponse(new OllamaChatMessage(role.stringValue(), content.stringValue()),
                done.booleanValue(), reason.stringValue(null));
    }
}
