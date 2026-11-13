package io.github.klaus10.localinferencegateway.application.port.out;

public class InvalidProviderResponse extends ProviderFailure {
    public InvalidProviderResponse(Throwable cause) {
        super(cause);
    }
}
