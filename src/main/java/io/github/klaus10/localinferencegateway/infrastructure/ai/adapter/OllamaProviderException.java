package io.github.klaus10.localinferencegateway.infrastructure.ai.adapter;

// Provider-specific failures stay inside the Ollama adapter package.
class OllamaProviderException extends RuntimeException {
    OllamaProviderException(String message) {
        super(message);
    }
}
