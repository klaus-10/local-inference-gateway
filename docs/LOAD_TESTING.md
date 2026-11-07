# Initial load-testing strategy

Status: planned experiments, not test results. No scripts, benchmarks, or numeric
SLOs are claimed. This strategy validates the [PRD](PRD.md) against the
[proposed architecture](ARCHITECTURE.md) and follows the [roadmap](ENGINEERING_ROADMAP.md).

## Objectives and hypotheses

Use k6 as the load generator. Begin with a single generator and controlled mock;
introduce the k6 Operator in a later Kubernetes stage when distributed generation
or repeatable cluster execution is needed. Validate streaming and cancellation
measurement support in the chosen k6 version before interpreting results; record
any required extension or supporting observation rather than substituting total
HTTP duration for token timing. See the official
[distributed testing guide](https://grafana.com/docs/k6/latest/testing-guides/running-distributed-tests/).

Test these hypotheses before choosing optimizations:

- With fixed backend behavior, gateway overhead is measurable and predictable.
- Beyond admitted capacity, bounded rejection replaces unbounded queue/memory growth.
- Cancellation and expiry release gateway capacity even when the runtime is slow.
- Backend failure and disruption produce classified outcomes without false stream success.
- Extra gateway replicas help only while gateway capacity is the bottleneck;
  constrained inference capacity remains constrained under HPA.

## Required measurements

Define clock boundaries, units, and sampling with each experiment. Use correlated
timestamps or spans for gateway components; avoid subtracting unrelated percentile
values. Report counts and sample sizes alongside distributions, including failures.

| Measurement | Definition / interpretation |
| --- | --- |
| Gateway-added latency | Gateway-owned processing and forwarding time, excluding measured queue residence and backend call time; report the decomposition and a direct-backend control where feasible. |
| Queue duration | Admission-to-dispatch wait, including expired/cancelled queued work. |
| Time to first token | Client request start to first actual generated content, excluding headers/empty framing; also record gateway-observed backend first-content time. |
| Streaming throughput | Generated tokens per second only when token counts are reliable; otherwise report bytes/chunks per second with that limitation. |
| Total latency | Client request start to terminal response/stream outcome, separated by outcome. |
| Throughput and rejection | Offered/achieved request rate, accepted/completed work, rejection counts/rates and reasons, queue and in-flight occupancy. |
| Cancellation and expiry | Client aborts and deadlines separately, propagation delay, gateway capacity-release delay, and observed remaining backend work. |
| Errors | Validation, admission, unavailable backend, transport, backend, deadline, and interrupted-stream outcomes without double-counting terminal requests. |
| Resource use and restarts | Gateway/backend/generator CPU and memory, JVM heap/GC, CPU throttling, OOM/restarts, and Pod readiness/replica events. |
| Corrupted-stream count | Reordered chunks, malformed framing, or false completion; classify expected interrupted streams separately. |

Record p50/p95/p99 for meaningful latency distributions, error/rejection ratios,
stream completion counts, recovery time, and the load generator's dropped
iterations or other capacity limitations. Label unavailable measurements explicitly.

## Workload profiles and scenarios

Record streaming/non-streaming mix, selected logical profiles, prompt and output
sizes, arrival pattern, concurrency, duration, warmup, and model parameters.
Use synthetic non-sensitive inputs. Keep deterministic mock tests separate from
real-runtime runs; record runtime/model versions, hardware, and model residency.
Hold the profile mix constant when comparing one changed variable.

| Scenario | Controlled experiment and evidence |
| --- | --- |
| Normal load | Stable offered load below saturation; establish latency, resource, and outcome baseline. |
| Gradual ramp | Increase arrival rate in recorded steps; locate queue growth, first rejections, and throughput plateau. |
| Spike | Jump from baseline to overload and return; observe admission bounds and recovery. |
| Sustained saturation | Hold load beyond capacity long enough to expose resource growth; observe bounded work and post-load recovery. |
| Client cancellation | Abort queued, dispatched, and streaming requests; confirm actual disconnect, capacity release, and backend cancellation limits. |
| Deadline expiry | Expire during queueing, pre-response wait, and streaming; verify one terminal outcome and cleanup. |
| Slow backend | Inject fixed delay/slow generation while holding load constant; separate queueing from backend latency. |
| Pre-stream failure | Fail before commitment; verify the documented status/error contract and released capacity. |
| Mid-stream failure | Fail after commitment and after generated content; verify valid preceding chunks, interruption detection, and no success marker or silent replay. |
| Gateway Pod termination | Terminate during mixed requests; compare graceful drain with abrupt loss and record affected requests/replacement time. |
| Backend Pod termination | Terminate a backend under load; measure health/selection changes, in-flight failures, and recovery. For an external runtime, record an equivalent process interruption separately. |
| Rolling update | Update gateway Pods under known load; correlate readiness, drain, request outcomes, and rollout completion. |
| HPA / bottleneck | Compare fixed replicas with HPA, first against a capable mock, then against fixed inference capacity; correlate scaling lag, contention, and throughput. |

## Environment record

Every run records the commit, dirty-tree state, reproduction commands, generator
version/options, gateway/JVM settings, image identities, configuration and limits,
backend/runtime/model versions, host CPU/RAM/accelerator, and competing workloads.
For Kubernetes, add cluster/version, node capacity, topology, replicas, requests/
limits, probe/drain settings, and HPA policy/metric source. Record network placement
and telemetry overhead. Redact credentials and content without hiding relevant
resource or timing settings.

## Experiment procedure

1. Open an issue with the hypothesis, independent variable, expected behavior,
   measurements, and failure conditions. Verify contract correctness at low load.
2. Calibrate the generator and measurement path. Confirm chunk visibility and
   actual client disconnection for stream/cancellation scenarios.
3. Record an unmodified baseline using the deterministic mock. Establish numeric
   performance, resource, cleanup, and recovery budgets from that evidence before
   release; freeze issue thresholds before acceptance runs, not after results.
4. Change one variable, warm up consistently, run the scenario, then observe
   recovery. Repeat enough to expose variability and record every repetition.
5. Compare raw distributions and terminal counts, inspect correlated telemetry,
   and distinguish gateway, generator, and inference bottlenecks.
6. Repeat applicable scenarios on the initial real runtime with a separate
   baseline. Publish conclusions, limitations, and follow-up issues.

## Evidence format and acceptance

Attach a run record to the issue/PR: hypothesis; commit and environment; exact
commands/configuration; baseline and thresholds; raw metrics and scenario counts;
representative redacted traces/logs and event timeline; comparison; interpretation;
and a pass/fail decision. Preserve failed runs and explain exclusions.

Acceptance requires reproducibility, correct documented terminal behavior, bounded
admission/resources, capacity release after cancellation/expiry, and recovery
within the baseline-derived budgets. Acceptance runs must show zero corrupted
streams as defined above. Expected disruption losses remain visible and must meet
the issue's agreed criteria. A throughput improvement alone is insufficient if
errors, tail latency, or resource use exceed their budgets.

If budgets are not established, measurements are missing, the generator is the
bottleneck, or results cannot be reproduced, record the run as inconclusive rather
than passing. HPA acceptance must explain the shared inference bottleneck; a higher
gateway replica count alone is not evidence of higher useful capacity.
