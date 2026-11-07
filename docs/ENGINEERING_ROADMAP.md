# Local Inference Gateway — Engineering Roadmap

## Purpose and technology direction

This roadmap defines an incremental delivery and learning strategy. It is separate
from the product requirements document (PRD); it does not replace the API contract
or decide every implementation detail.

Local Inference Gateway is a readable, application-level gateway exposing one
OpenAI-compatible API and operationally orchestrating requests to local inference
runtimes such as Ollama, llama.cpp, or vLLM. Those runtimes execute the models;
the gateway handles the request lifecycle and operational routing.

Implement the gateway in **Java**. The project supports a career direction in
senior Java, payments, and backend engineering, and addresses interview feedback
identifying Java depth as a growth area. Use **Kubernetes** as the deployment and
experimentation environment: learning Kubernetes does not require writing the
gateway in Go. Use **k6** for load testing, introducing the **k6 Operator** when
distributed Kubernetes testing has a demonstrated purpose. Defer **Go** until a
real Kubernetes controller/operator or another cloud-native component needs it.

The MVP uses fixed logical model profiles and operational routing to configured
backends. Semantic prompt classification, Jev, automatic model selection,
automatic model loading/unloading, cloud providers, and a chat UI are out of
scope. Connect one real local runtime after establishing a deterministic baseline;
additional runtime integrations must earn their scope through a focused issue.

## Learning and delivery principles

- **Isolate one dimension at a time.** Keep the workload and backend behavior
  fixed when changing deployment, resources, or scaling policy.
- **Write hypotheses before choosing tools.** State the expected behavior, the
  variable to change, and the observation that would disprove the hypothesis.
- **Use measurements as evidence.** Record the commit, commands, configuration,
  environment and resource budget, workload, raw results, and interpretation.
  Distinguish observations from assumptions and repeat surprising results.
- **Treat readability as a feature.** Prefer explicit request lifecycles, small
  changes, and explainable failure behavior. Choose frameworks and implementation
  techniques when a stage requires them, documenting material tradeoffs in ADRs.

### Learning collaboration agreement

The user owns and writes the implementation. The assistant acts as teacher and
support: explaining concepts, asking diagnostic and design questions, reviewing
reasoning and evidence, identifying gaps, and offering hints progressively. A
complete implementation recipe or assistant-written solution requires an explicit
request from the user for that mode.

Each stage begins with the user articulating a hypothesis and proposed design,
followed by experimentation and reflection on the results. The objective is
durable understanding and independent engineering judgment, not merely delivery
speed.

## Incremental stages

Each stage builds on the previous baseline. Set numerical acceptance thresholds
in the relevant issue before running an experiment; they must fit the available
hardware and workload. A stage exits on recorded evidence, not tool installation.

### 1. Java gateway locally with a deterministic mock runtime

- **Concepts:** API boundaries, fixed profile routing, Java concurrency and resource
  ownership, deadlines, cancellation, bounded in-flight work, and error handling.
- **Deliverable / experiment:** A locally runnable Java gateway and controllable
  mock backend with repeatable success, delay, and failure behavior. Exercise the
  agreed OpenAI-compatible contract, routing, and request lifecycle before adding
  infrastructure. Validate one real runtime against that contract afterward.
- **Evidence:** Reproduction commands, contract checks, selected profile/backend,
  latency baseline, and outcomes for invalid input, timeout, cancellation, and
  backend failure. Record mock and real-runtime results separately.
- **Exit:** Requests reach the configured backend; expected responses and failures
  are reproducible; timed-out or cancelled work releases gateway resources within
  a defined bound. Another contributor can run the baseline locally.

### 2. Containerization

- **Concepts:** Image construction, process lifecycle, external configuration,
  container networking, and repeatable execution.
- **Deliverable / experiment:** Package the same gateway and run it with the mock
  backend in containers. Compare behavior with the local baseline.
- **Evidence:** Build/run commands, image identity, configuration, startup time,
  signal handling, and contract-check results.
- **Exit:** A clean build runs without machine-specific paths or embedded secrets;
  the container preserves the local contract and shuts down predictably.

### 3. Kubernetes fundamentals

- **Concepts:** Namespace, Pod, Deployment, Service, ConfigMap, and Secret;
  reconciliation, service discovery, and configuration boundaries.
- **Deliverable / experiment:** Deploy the gateway and mock backend in an isolated
  Namespace. Route traffic through a Service; supply configuration with ConfigMaps
  and sensitive values with Secrets, using dummy credentials for experiments.
- **Evidence:** Cluster/version and deployment commands, manifests, resource
  relationships, endpoint checks, configuration changes, and relevant events.
- **Exit:** A contributor can deploy and remove the environment, explain each
  resource, and reproduce request routing and configuration behavior without
  committing credentials. See [Kubernetes concepts](https://kubernetes.io/docs/concepts/).

### 4. Probes, termination, and rolling updates

- **Concepts:** Startup, readiness, and liveness; graceful termination, request
  draining, termination grace periods, and rollout availability.
- **Deliverable / experiment:** Define distinct probe semantics. Roll out a new
  version and terminate a Pod during slow requests; observe routing changes,
  in-flight completion, cancellation, and bounded shutdown.
- **Evidence:** Probe transitions, rollout timeline, completed/failed requests,
  drain duration, and forced terminations under a fixed workload.
- **Exit:** Unready Pods stop receiving new Service traffic after propagation;
  accepted work drains or ends with a documented outcome within the grace period.
  A failed inference backend does not cause a gateway liveness restart loop.
  Consult the [official probe guide](https://kubernetes.io/docs/tasks/configure-pod-container/configure-liveness-readiness-startup-probes/).

### 5. Resource budgets and JVM behavior

- **Concepts:** CPU/memory requests and limits, scheduling, CPU throttling,
  JVM heap versus total process memory, garbage collection, and OOM termination.
- **Deliverable / experiment:** Vary one resource setting at a time against the
  same mock workload. Compare JVM behavior under CPU and memory pressure.
- **Evidence:** JVM/version and settings, requests/limits, CPU throttling, heap and
  process memory, GC pauses, latency, throughput, and restart/OOM events.
- **Exit:** Explain observed throttling and memory failures, select a documented
  baseline with memory headroom, and reproduce both healthy and constrained runs.
  See [resource management](https://kubernetes.io/docs/concepts/configuration/manage-resources-containers/).

### 6. Metrics, logs, and traces

- **Concepts:** Request rate, errors, latency, saturation, correlation, and the
  distinction between gateway overhead and backend execution time.
- **Deliverable / experiment:** Use Prometheus metrics, Grafana dashboards,
  structured logs, and OpenTelemetry traces to follow a request through the
  gateway to its backend boundary. Inject delay and failure to test diagnosis.
- **Evidence:** Dashboard queries/exports, representative redacted logs and traces,
  request/error counts, latency percentiles, in-flight work, and JVM/resource data.
- **Exit:** A contributor can locate the cause of an injected failure or slowdown
  using correlated signals. Labels have bounded cardinality; prompts, credentials,
  and response bodies are excluded from routine telemetry.
  See [Kubernetes observability](https://kubernetes.io/docs/concepts/cluster-administration/observability/).

### 7. Load testing with k6

- **Concepts:** Workload models, offered versus achieved throughput, latency
  distributions, saturation, overload behavior, and load-generator limits.
- **Deliverable / experiment:** Create repeatable k6 scenarios for normal traffic,
  spikes, saturation, client cancellation, and slow/failing backends. Validate that
  the cancellation scenario actually closes requests and releases gateway work.
  Start with one generator; adopt the k6 Operator when distributed generation or
  repeatable cluster execution is needed.
- **Evidence:** Scripts, workload and payload/profile mix, warmup and duration,
  thresholds, p50/p95/p99 latency, throughput, errors, dropped iterations,
  resource use, and generator capacity. Separate mock capacity from inference
  capacity and record backend/model/hardware details for real-runtime runs.
- **Exit:** Scenarios reproduce the baseline and overload boundary, evaluate
  predefined thresholds, and show recovery and bounded resource use after load
  falls. Generator limitations are identified before attributing a bottleneck to
  the gateway. See [distributed testing with the k6 Operator](https://grafana.com/docs/k6/latest/testing-guides/running-distributed-tests/).

### 8. HPA experiments and inference capacity

- **Concepts:** Horizontal Pod Autoscaler (HPA), metric prerequisites, resource
  requests, scaling lag, stabilization, and shared downstream bottlenecks.
- **Deliverable / experiment:** Compare a fixed replica count with HPA under the
  same workload. First test gateway pressure against a capable mock, then hold
  inference capacity fixed while changing gateway replicas.
- **Evidence:** Scaling policy and metric source, replica/metric timeline,
  throughput, tail latency, errors, in-flight work, and backend utilization.
- **Exit:** Explain when extra gateway replicas help and when they only increase
  downstream contention. **Scaling gateway Pods does not scale constrained
  inference capacity.** Record that boundary and a policy supported by the results.
  See [Horizontal Pod Autoscaling](https://kubernetes.io/docs/concepts/workloads/autoscaling/horizontal-pod-autoscale/).

### 9. Disruption experiments and final evidence

- **Concepts:** Reconciliation, Pod replacement, failure containment, recovery
  time, and the difference between graceful shutdown and abrupt loss.
- **Deliverable / experiment:** Under a known workload, delete a gateway Pod,
  interrupt a backend, and restore it. Compare normal termination with abrupt
  loss, then repeat the representative scenarios against the real local runtime.
- **Evidence:** Failure/recovery timeline, affected requests, replacement and
  readiness events, telemetry, recovery time, and comparison with the baseline.
  Assemble commands and results with known limitations and unresolved questions.
- **Exit:** Recovery and request outcomes meet the issue's stated criteria;
  unfinished work is explicitly tracked. Another contributor can reproduce the
  final demonstration and explain both successful recovery and unavoidable loss.

### 10. JVM versus GraalVM Native Image evaluation (later stage)

Begin only after the standard JVM gateway is correct and has a recorded
Kubernetes/load-test baseline. This is an experiment, not an accepted production
runtime decision or a prerequisite for completing the MVP.

- **Concepts:** Closed-world and ahead-of-time (AOT) compilation constraints,
  reachability metadata, startup/readiness, memory, steady-state throughput and
  latency, build/test cost, observability/debuggability, and operational tradeoffs.
- **Deliverable / experiment:** Compare behaviorally equivalent JVM and Native
  Image deployments under identical correctness and load scenarios, holding
  workload, backend capacity, hardware, and resource budgets constant.
- **Evidence:** Record build duration, artifact/container size, time to readiness,
  idle/loaded memory, CPU, gateway-added latency, time to first token, throughput,
  cancellation/failure behavior, and rollout/scale behavior. Document compatibility
  adjustments, test effort, and observability/debugging differences alongside
  steady-state results.
- **Exit:** Write an evidence-based decision to support Native Image, keep it
  experimental, or reject it for this project, explaining the operational tradeoffs.

## GitHub traceability

Track delivery under one **Operational Orchestration MVP** milestone. Split stages
into focused issues and reviewable PRs; a stage may require several issues. Link
each PR to its issue and its verification evidence. This roadmap does not itself
create those GitHub objects.

Every issue records:

1. **Problem:** What operational behavior or knowledge gap needs work?
2. **Expected behavior:** What observable result and acceptance thresholds define
   success, including relevant failure outcomes?
3. **Experiment:** What hypothesis, controlled change, workload, and reproduction
   steps will test it?
4. **Evidence:** What results, configuration, and interpretation will be attached
   before closing the issue?

Use architecture decision records (ADRs) for material technical decisions: context,
alternatives, decision, consequences, and supporting evidence. Record framework,
concurrency, routing, and deployment choices when they become necessary; keep the
roadmap focused on outcomes. Store implementation and experiment artifacts in
their relevant delivery changes rather than expanding this document into a PRD.

## Completion outcomes

- **Java:** Explain and demonstrate the gateway's request lifecycle, concurrency,
  cancellation, resource ownership, and JVM behavior under measured pressure.
- **Kubernetes:** Deploy reproducibly, explain the core resources, and demonstrate
  configuration, probes, rollouts, resource budgets, replacement, and HPA behavior.
- **Reliability:** Demonstrate bounded overload and shutdown behavior, documented
  request outcomes during failures, and repeatable recovery within stated targets.
- **Observability:** Diagnose injected gateway/backend problems with correlated
  metrics, logs, and traces, including gateway overhead and backend timing.
- **Performance testing:** Run and interpret repeatable k6 scenarios, identify
  gateway, generator, and inference bottlenecks, and support scaling conclusions
  with comparable evidence.

The milestone is complete when these outcomes and the agreed product acceptance
criteria have evidence, with limitations documented. Tool deployment alone is
insufficient evidence of completion.
