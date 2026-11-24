package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceRequestBean;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceResponseBean;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceStreamEventBean;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
public class InferenceController {

    private final InferenceCreateDelegate inferenceCreateDelegate;

    @Autowired
    public InferenceController(InferenceCreateDelegate inferenceCreateDelegate) {
        this.inferenceCreateDelegate = inferenceCreateDelegate;
    }

    @PostMapping("/v1/inferences")
    public Mono<InferenceResponseBean> sendMessage(@Valid @RequestBody InferenceRequestBean requestBean) {
        return inferenceCreateDelegate.message(requestBean);
    }

    @PostMapping(path = "/v1/inferences/streams", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<InferenceStreamEventBean>> sendMessageStream(
            @Valid @RequestBody InferenceRequestBean requestBean, ServerHttpResponse response) {
        return inferenceCreateDelegate.messageStream(requestBean, response);
    }
}
