# ADR 0002: Use Kubernetes as the deployment and experimentation environment

## Status

Accepted. Deployment resources and experiments are not yet implemented.

## Context

The project needs evidence about operational behavior beyond local happy-path
requests: service discovery, configuration, readiness, termination, resource
pressure, disruption, and scaling. Kubernetes provides an environment in which
these behaviors can be explored while developing relevant backend/platform skills.
Adding it before deterministic local behavior would obscure causes of failure.

## Decision

Use Kubernetes as the deployment and experimentation environment, after proving
the Java gateway locally against a deterministic mock and then containerizing it.
Introduce one platform concern at a time through the [roadmap](../ENGINEERING_ROADMAP.md).

Experiments will cover Deployments, Services, Namespace/configuration boundaries
with ConfigMaps and Secrets; probes, graceful shutdown and draining; resource
requests/limits and JVM behavior; metrics/logs/traces; disruption and replacement;
HPA; and later distributed tests with the k6 Operator.

Kubernetes is not part of the product's public API. Keep Kubernetes resource and
lifecycle details in deployment/integration boundaries so they do not contaminate
the core domain. The gateway remains understandable and runnable locally.

## Consequences

- Platform behavior can be tested reproducibly, with manifests and environment
  details delivered in future focused changes rather than implied by this ADR.
- Cluster setup, telemetry, and resource contention add cost and experimental
  variables; local/mock baselines and controlled comparisons remain necessary.
- HPA scales gateway Pods, not constrained inference capacity. Experiments must
  distinguish gateway bottlenecks from shared runtime/accelerator limits.
- Runtime placement depends on available hardware; external local backends are
  possible if the network/topology and disruption-test differences are recorded.

## Alternatives considered

- **Bare processes only:** The simplest starting point and retained for local
  behavior development, but insufficient for Pod lifecycle and HPA experiments.
- **Docker Compose only:** Useful for multi-container local execution with lower
  platform overhead, but does not exercise Kubernetes probes, reconciliation,
  Deployments, or HPA. It can support local work without replacing this environment.

## Follow-up

Choose a cluster setup when deployment work begins; establish a reproducible
topology and resource budget; document access controls and cleanup. Add platform
experiments incrementally, following the [load-testing strategy](../LOAD_TESTING.md).
Introduce the k6 Operator only after single-generator evidence establishes a need.
