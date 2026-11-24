# Local Inference Gateway

Local inference runtimes expose model execution, but applications also need
predictable behavior when requests queue, clients disconnect, or backends fail.
This project explores that operational boundary through a readable,
application-level gateway.

The proposed gateway exposes its own API at `POST /v1/inferences` and operationally
orchestrates requests to local inference runtimes such as Ollama, llama.cpp, or
vLLM. The runtimes perform inference. Clients explicitly choose a fixed logical
model profile; the gateway routes within its configured eligible deployments.

## Status

The initial non-streaming inference path through local Ollama is implemented in
Java/WebFlux and packaged as a non-root Java 25 container with a Docker Compose
topology. Kubernetes manifests, load-test scripts, and benchmark results are not
yet available. Kubernetes remains the planned deployment and experimentation
environment. See the [container checkpoint evidence](docker/README.md#7-containerized-gateway-checkpoint--2026-11-16)
and the earlier [host-gateway smoke evidence](docker/README.md#6-gateway-non-streaming-smoke-evidence--2026-11-13).

## Local development

Use JDK 25 and the checked-in Gradle Wrapper:

```sh
./gradlew clean test build
./gradlew bootRun
```

Builds and tests require no database, cloud service, or local inference runtime.
The running application exposes Actuator health at `/actuator/health` and the
OpenAPI description at `/v3/api-docs` on the default port 8080.

Export the OpenAPI description explicitly:

```sh
./gradlew generateOpenApiDocs
```

This task starts a temporary application on `127.0.0.1:18080`, writes
`build/openapi/openapi.json`, and stops it afterward. Keep that port available.
The specification includes the gateway's `POST /v1/inferences` operation.
Export is independent of ordinary builds; generated output stays under `build/`.

## Streaming inference

Send the usual inference request to `POST /v1/inferences/streams` with
`"stream": true` and accept `text/event-stream`. The gateway sends ordered
`delta` events with a JSON `delta` string and one `completed` event with
`finishReason` (`stop`, `length`, or `other`) when generation finishes.
Every event includes the same inference `id` and logical `model` in its JSON data.
SSE event IDs use that inference ID followed by a colon and a zero-based sequence
number. Clients reconstruct the answer by appending the delta strings in order.

An error before the response commits uses the HTTP problem response. A provider
failure after commitment ends the stream. Treat an open stream that closes before
`completed` as interrupted.

## MVP scope

- Fixed logical model profiles and a local catalog of configured deployments.
- A deterministic mock and one initial real local runtime integration.
- Bounded admission and queueing, deadlines, cancellation, and defined streaming
  failure behavior.
- Health-aware selection within the requested profile and unified telemetry.

Semantic prompt classification, Jev, automatic model selection, automatic model
loading/warming/unloading, cloud providers, a chat UI, an agent framework, and a
model marketplace are outside the MVP.

## Documentation

| Document | Purpose |
| --- | --- |
| [Product requirements](docs/PRD.md) | Required product behavior and acceptance outcomes |
| [Proposed architecture](docs/ARCHITECTURE.md) | Boundaries, terminology, and request lifecycle |
| [Engineering roadmap](docs/ENGINEERING_ROADMAP.md) | Incremental delivery and learning stages |
| [Load-testing strategy](docs/LOAD_TESTING.md) | Hypotheses, scenarios, measurements, and evidence |
| [ADR 0001: Java](docs/adr/0001-use-java-for-the-gateway.md) | Gateway language decision |
| [ADR 0002: Kubernetes](docs/adr/0002-use-kubernetes-as-the-test-environment.md) | Deployment and experimentation decision |
| [ADR 0003: Gateway-native API](docs/adr/0003-use-a-gateway-native-inference-contract.md) | Public contract and provider adapter boundaries |
| [Domain glossary](CONTEXT.md) | Conversation, Message, Inference, and Delta |
| [Container and Ollama smoke guide](docker/README.md#7-containerized-gateway-checkpoint--2026-11-16) | Container build, lifecycle, recovery, real-runtime evidence, and reproduction procedure |
