# Product requirements

Status: proposed MVP specification; no implementation is claimed.

## Problem

Applications using local inference need a stable API and explicit outcomes when
capacity is exhausted, a client cancels, or a runtime fails. Direct runtime
integration leaves each application to handle these operational concerns.

Local Inference Gateway provides a gateway-native API over configured local
inference deployments. It manages operational request behavior while inference
runtimes execute models. Its value is predictable orchestration, not deciding
which model best understands a prompt.

## High-level design

```mermaid
flowchart LR
    Client[Local application] -->|Explicit logical profile| Gateway[Local Inference Gateway]
    Catalog[Local model catalog] --> Gateway
    Gateway -->|Operational routing| Mock[Deterministic mock]
    Gateway --> Runtime[Initial local inference runtime]
    Runtime --> Model[Loaded model deployment]
    Gateway --> Telemetry[Metrics and traces]
```

The client chooses a fixed logical profile. The gateway admits eligible work,
selects a healthy deployment for that profile, and forwards the request. Runtime
responses return through the same API. See the [proposed architecture](ARCHITECTURE.md)
for responsibilities and boundaries.

## Product scope

| Capability | Required MVP behavior |
| --- | --- |
| Public API | Provide a documented gateway-native contract at `POST /v1/inferences` for request/response and streaming behavior; claim no OpenAI or Anthropic compatibility. |
| Profiles and catalog | Accept an explicit fixed logical profile through the public model identifier. Expose a local catalog of available configured profiles; unknown or unavailable profiles have documented outcomes. |
| Runtime integration | Support a deterministic mock for controlled behavior and one initial real local inference runtime. Record the supported runtime/version and compatibility limits. |
| Admission and queueing | Bound accepted in-flight and queued work; reject excess work predictably. Queue residence counts against the request deadline. |
| Deadlines and cancellation | End expired or disconnected requests, release gateway capacity within an agreed bound, and attempt cancellation of dispatched work. Disclose runtime cancellation limits. |
| Health-aware selection | Select only eligible deployments within the explicitly requested profile using operational health/capacity information. If none are available, return a documented failure. |
| Streaming | Preserve chunk order and valid framing. Distinguish failures before response commitment from interruptions afterward; never present a truncated response as successful completion. |
| Observability | Provide unified request metrics and correlated traces for admission, queueing, backend calls, and terminal outcomes, including failures and cancellations. |

Non-goals: semantic prompt classification; Jev; automatic model selection;
automatic model load, warm, or unload; cloud providers; chat UI; agent framework;
model marketplace; message persistence; conversation endpoints. Conversations are
not modeled in the MVP. Runtime provisioning and model quality evaluation are
also outside the gateway's operational responsibility. See
[ADR 0003](adr/0003-use-a-gateway-native-inference-contract.md) and the
[domain glossary](../CONTEXT.md) for contract boundaries and terminology.

## Development steps traced on GitHub

Use one **Operational Orchestration MVP** milestone, with focused issues and
reviewable PRs linked to evidence. Each issue states its problem, expected
behavior, experiment, and evidence. These are planned tracking conventions;
this document does not imply that GitHub objects already exist.

1. Define the gateway-native API details, profile/catalog behavior, and terminal
   outcomes, then prove them with the deterministic mock.
2. Validate one real runtime against the same contract and record its limits.
3. Demonstrate deployment, lifecycle, resource, and observability behavior.
4. Validate load, scaling limits, disruption, and reproducibility before release.

The [roadmap](ENGINEERING_ROADMAP.md) owns the delivery sequence and learning
experiments. Material technical choices belong in ADRs.

## Non-functional requirements

- **Performance:** Gateway-added latency, queue delay, throughput, and streaming
  behavior remain within budgets established from a recorded baseline before
  release. Results identify hardware, workload, and backend capacity.
- **Reliability:** Every accepted request has an observable terminal outcome.
  Overload, rollout, and backend failure produce documented behavior and recovery
  within baseline-derived targets; interrupted streams never count as success.
- **Resource safety:** Gateway memory, in-flight work, and queue occupancy remain
  bounded under sustained overload. Cancellation, expiry, and completion reclaim
  capacity within a measured, agreed bound.
- **Privacy/security:** Requests reach only configured local destinations.
  Routine telemetry and committed artifacts reveal no prompts, response bodies,
  or credentials. Access is limited to the documented trusted local environment.
- **Observability:** Outcomes are attributable to admission, queueing, gateway,
  backend, or client behavior; correlated signals explain injected faults without
  requiring access to prompt contents.
- **Compatibility:** The gateway-native contract behaves consistently
  across the mock and initial runtime, with deviations documented and verified.
- **Maintainability:** Contributors can explain request ownership and failure
  outcomes from the documentation and review focused changes independently.
- **Testability:** Another contributor can reproduce contract checks and controlled
  failure/load experiments from a recorded configuration and commit.

## Success criteria

Release requires linked evidence for all of the following:

- Contract checks cover catalog/profile validation, success, overload, unavailable
  backend, deadline expiry, cancellation, and pre-/mid-stream failure on the mock;
  applicable checks also pass on the initial real runtime.
- Admission and queue limits hold during sustained overload, and gateway capacity
  returns to baseline after completion, cancellation, and failure.
- Streaming checks record zero reordered chunks, malformed gateway framing, or
  false successful completions in the acceptance runs. Expected interruptions
  are reported separately from stream corruption.
- Performance and resource measurements meet budgets established from a recorded
  baseline before release. Numeric budgets remain unagreed until that baseline;
  an issue must record them before acceptance experiments run.
- Rollout, Pod replacement, and backend failure meet recorded outcome and recovery
  targets, with unavoidable request loss and runtime limitations disclosed.
- Telemetry explains the injected failures, and a contributor reproduces the
  representative demonstration using the [load-testing strategy](LOAD_TESTING.md).
