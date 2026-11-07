# ADR 0001: Use Java for the gateway

## Status

Accepted. The language decision is accepted; implementation has not started.

## Context

Local Inference Gateway is an application-level orchestration service. The project
also supports the maintainer's senior Java/payments/backend career direction;
prior interview feedback identified Java depth as a growth area. Request lifecycle
work offers relevant practice in concurrency, streaming, cancellation, resilience,
observability, and JVM behavior in containers.

Kubernetes is the intended deployment/test environment, but using it does not
require implementing application services in Go.

## Decision

Implement the gateway in Java. Keep framework/version and concurrency model
selection for a focused technical decision when contract and lifecycle experiments
provide context. Use [the roadmap](../ENGINEERING_ROADMAP.md) to develop behavior
locally before adding platform variables.

## Consequences

- The main implementation directly develops Java backend skills and provides
  evidence about cancellation, resource ownership, and JVM/container behavior.
- Contributors must measure streaming, concurrency, and memory behavior rather
  than assume a framework supplies the required semantics.
- Go learning is deferred until a real controller/operator or another cloud-native
  component requires it. This decision does not establish Java as universally
  superior or require future components to share the gateway language.

## Alternatives considered

- **Go gateway:** Relevant to cloud-native tooling, but less aligned with the
  immediate Java-depth objective. Kubernetes deployment alone does not justify it.
- **Split implementation across Java and Go immediately:** Adds integration and
  learning variables before a separate component has a demonstrated need.

## Follow-up

Record Java/toolchain and framework choices with their tradeoffs; prove lifecycle
behavior against the mock; measure JVM behavior under resource pressure. Revisit
Go when an issue demonstrates the need for a distinct cloud-native component.
See [ADR 0002](0002-use-kubernetes-as-the-test-environment.md) for platform scope.
