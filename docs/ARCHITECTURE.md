# Proposed architecture v0 — not yet implemented

This document describes a candidate design for the [product requirements](PRD.md).
Component names describe responsibilities, not existing classes or services.
[ADR 0001](adr/0001-use-java-for-the-gateway.md) selects Java;
[ADR 0002](adr/0002-use-kubernetes-as-the-test-environment.md) selects the deployment
and experimentation environment.

## Terminology

The [domain glossary](../CONTEXT.md) defines Conversation, Message, Inference, and
Delta. Inference owns execution and streaming; deltas are not complete Messages.

| Term | Meaning |
| --- | --- |
| Model family / model | A family groups related models; a model identifies a specific trained artifact/variant. Neither term identifies a running server. |
| Inference runtime | Software that executes models, such as Ollama, llama.cpp, or vLLM. |
| Model deployment / instance | A configured serving target for a specific model on a runtime, with an endpoint and finite capacity. It is distinct from the model artifact. |
| Logical model profile | A fixed public identifier explicitly chosen by the client, mapped by configuration to compatible model deployments. It is not inferred from prompt contents. |
| Local model catalog | The configured view of profiles and their deployments, with operational availability. Public catalog data must not expose internal endpoints or secrets. |

## System context and trust boundary

```mermaid
flowchart LR
    subgraph Local[Trusted local environment]
        Client[Application] -->|POST /v1/inferences| Gateway[Java gateway]
        Config[Operator configuration] --> Gateway
        Gateway --> Mock[Deterministic mock]
        Gateway --> Runtime[Local runtime deployment]
        Runtime --> Model[Model execution]
        Gateway --> Signals[Local telemetry collection]
    end
```

The gateway owns API validation, catalog/profile resolution, bounded admission,
queueing, operational selection, deadlines, response forwarding, cancellation,
and its own telemetry. The runtime owns token generation, model execution,
accelerator scheduling, and runtime-side capacity. Operators supply deployed
models, endpoints, resource budgets, and access configuration.

The gateway does not classify prompt intent, choose a model automatically,
provision/load/warm/unload models, or guarantee that a runtime has stopped work
after a connection closes. It is not a public multi-tenant service or a cloud
provider abstraction.

The initial trust boundary is a controlled local host or cluster network with
trusted clients and configured destinations. Local placement alone does not
provide authentication or confidentiality. Bind/exposure, credential handling,
and network access policy must be resolved and documented before deployment;
internet exposure requires a separate security design. Clients cannot supply
arbitrary backend URLs.

## Conceptual components

| Responsibility | Boundary |
| --- | --- |
| API boundary | Validate the supported contract, resolve explicit profiles, report public errors, and frame responses. |
| Catalog/configuration view | Map fixed profiles to compatible configured deployments and expose the public catalog. |
| Admission and request lifecycle | Own queue/in-flight limits, deadline accounting, cancellation, and terminal outcome accounting. |
| Operational selector | Choose an eligible deployment within the requested profile using health and capacity signals. |
| Runtime adapter | Translate the supported contract to the initial runtime and mock; report runtime-specific limits. |
| Telemetry boundary | Correlate admission, queueing, backend, response, and terminal outcomes without recording content. |

The public contract is gateway-native, as recorded in
[ADR 0003](adr/0003-use-a-gateway-native-inference-contract.md). Runtime-specific
DTOs and fields, including Ollama's, stay within runtime adapters. Future OpenAI
or Anthropic compatibility belongs in inbound adapters, not the core domain.

These responsibilities may coexist in one process. Framework, concurrency model,
queue discipline, and precise routing policy remain deferred decisions.

## Request lifecycle

```mermaid
flowchart TD
    Receive[Receive request and start deadline] --> Validate{Contract and profile valid?}
    Validate -->|No| Reject[Return documented error]
    Validate -->|Yes| Admit{Admission available?}
    Admit -->|No| Reject
    Admit -->|Yes| Queue[Bounded wait within deadline]
    Queue --> Select{Eligible deployment?}
    Select -->|No| Fail[Fail before response commitment]
    Select -->|Yes| Dispatch[Dispatch with remaining deadline]
    Dispatch --> Ready{Response ready?}
    Ready -->|Failure before commit| Fail
    Ready -->|Yes| Commit[Commit response status and headers]
    Commit --> Forward[Forward response or ordered stream]
    Forward --> Outcome[Complete or report interruption]
    Queue -.-> Stop[Cancellation or deadline expiry]
    Dispatch -.-> Stop
    Forward -.-> Stop
    Stop --> Cleanup[Cancel outstanding work and release ownership]
    Reject --> Record[Record terminal outcome]
    Fail --> Cleanup
    Outcome --> Cleanup
    Cleanup --> Record
```

Queue residence consumes the request's deadline. Selection never changes the
requested profile. Health information is advisory and may be stale, so dispatch
must still handle a backend failure. Terminal accounting must occur once despite
races between completion, timeout, and client disconnect.

## Streaming commit and failure boundaries

The response becomes committed when status and headers are sent to the client;
this may precede the first token. Before that point, validation, admission,
selection, or backend failure can return a documented API error. After commitment,
the status cannot be replaced with a new error response.

For a committed stream, preserve ordered valid framing. On failure, use only a
failure indication supported by the gateway-native contract and terminate
the stream; otherwise terminate without a success marker. Record the terminal
failure even when the client cannot receive an explanation. Never append a
standalone JSON error into a token stream or silently restart generation on
another deployment. The exact error encoding and stream event shapes require
contract agreement before implementation.

Client disconnect or deadline expiry cancels queued work or attempts to cancel
the dispatched call. Gateway-owned capacity must be released within an agreed
bound; backend cancellation is best effort and its actual behavior must be
measured. Runtime execution may continue after gateway cleanup. Retry and
failover policy remains undecided; no transparent replay is assumed, especially
after commitment or when prior runtime work may still be active.

## Configuration and state assumptions

Profiles, deployment mappings, supported capabilities, endpoints, and capacity
budgets are operator-provided configuration. The mock supplies deterministic
health, delay, and failure controls. One real runtime is integrated first.

Request ownership and observed health/capacity are transient operational state;
message persistence and conversation endpoints are outside the MVP, and no
Conversation is modeled. Configuration reload semantics, health freshness,
persistence needs, and coordination of capacity across replicas remain open.
Per-Pod limits alone cannot enforce a shared backend's global limit;
the multi-replica admission design must address that before scaling experiments.

## Observability boundary

Prometheus/Grafana and OpenTelemetry are the planned metrics, visualization, and
trace tooling. Correlate gateway spans and structured logs from admission through
cleanup, separating queue time, gateway processing, and backend wait/stream time.
Runtime-internal spans exist only if the runtime supports them; do not fabricate
model execution timing from a gateway boundary measurement. Keep labels bounded
and exclude prompts, response bodies, and credentials from routine telemetry.
Metric definitions and acceptance evidence belong in [load testing](LOAD_TESTING.md).

## Proposed deployment/test topology

Develop locally against the mock, then containerize. In Kubernetes, the candidate
topology uses a Namespace, gateway Deployment and Service, backend serving targets,
ConfigMaps/Secrets, and telemetry collection. There are no manifests yet. Runtime
placement depends on hardware; a backend may run outside the cluster if recorded
explicitly. Kubernetes details remain outside the public API and core domain.

Experiments will cover probes, draining, rollouts, JVM resources, disruption, and
HPA. **Scaling gateway Pods does not create inference capacity.** Additional
replicas can instead increase contention for a fixed runtime. Distinguish gateway
capacity experiments from runtime capacity experiments.

## Decisions still required

- Request/response fields for `POST /v1/inferences`, stream error encoding, and
  runtime/version.
- Java framework/version and concurrency/streaming model.
- Admission budgets, queue discipline, health rules, selection, and any retry policy.
- Cross-replica backend capacity accounting and configuration update behavior.
- Deployment access controls, credential handling, and telemetry retention.

Resolve these through focused issues and ADRs when evidence is available; this
proposal does not select a scheduler, persistence technology, or routing algorithm.
