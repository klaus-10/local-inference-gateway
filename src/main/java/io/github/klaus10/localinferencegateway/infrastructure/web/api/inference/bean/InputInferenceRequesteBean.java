package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record InputInferenceRequesteBean(@NotBlank @Pattern(regexp = "user") String role,
                                         @NotBlank String content) {
}
