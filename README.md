# Local Inference Gateway

Local inference runtimes expose model execution, but applications also need
predictable behavior when requests queue, clients disconnect, or backends fail.
This project explores that operational boundary through a readable,
application-level gateway.

The proposed gateway exposes one OpenAI-compatible API and operationally
orchestrates requests to local inference runtimes such as Ollama, llama.cpp, or
vLLM. The runtimes perform inference. Clients explicitly choose a fixed logical
model profile; the gateway routes within its configured eligible deployments.

## Status

Planning and foundation documentation only. Application code, deployment
manifests, load-test scripts, and benchmark results are not yet available.
Java is the accepted gateway language; Kubernetes is the deployment and
experimentation environment. Behavior will be developed locally first.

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
