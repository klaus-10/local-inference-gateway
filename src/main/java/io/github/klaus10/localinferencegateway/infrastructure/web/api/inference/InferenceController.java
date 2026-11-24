package io.github.klaus10.localinferencegateway.infrastructure.web.api.inference;

import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceRequestBean;
import io.github.klaus10.localinferencegateway.infrastructure.web.api.inference.bean.InferenceResponseBean;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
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
}
