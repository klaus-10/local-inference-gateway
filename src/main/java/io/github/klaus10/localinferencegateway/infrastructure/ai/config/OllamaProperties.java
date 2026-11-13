package io.github.klaus10.localinferencegateway.infrastructure.ai.config;

import io.github.klaus10.localinferencegateway.application.port.out.ModelCatalog;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

@ConfigurationProperties("gateway.ollama")
public record OllamaProperties(String baseUrl, Map<String, String> models) implements ModelCatalog {
    public OllamaProperties {
        models = Map.copyOf(models);
    }

    @Override
    public boolean supports(String logicalModel) {
        return models.containsKey(logicalModel);
    }
}
