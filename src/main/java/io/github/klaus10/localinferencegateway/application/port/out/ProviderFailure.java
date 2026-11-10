package io.github.klaus10.localinferencegateway.application.port.out;

public class ProviderFailure extends RuntimeException {
    public ProviderFailure(Throwable cause) {
        super("Provider call failed", cause);
    }
}
