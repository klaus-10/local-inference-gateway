package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record InferenceStreamEventBean(String id, String model, String delta, String finishReason) {
}
