# Guide: Isolated LLM Architecture via Docker Compose & Bash

This guide details the steps to deploy an isolated, multi-model infrastructure on Apple Silicon (M3). Each Language
Model runs in its own **dedicated Docker container** with independent storage and ports, fully automated via a Bash
entrypoint script.

---

## 1. Project Directory Structure

```text
llm-microservices/
├── docker-compose.yml
├── start-models.sh
└── README.md
```

---

## 2. Docker Compose Configuration (`docker-compose.yml`)

This configuration creates two distinct Ollama instances. Ports are mapped uniquely on the host machine to prevent
collisions, and data is persisted using dedicated named volumes.

```yaml
version: '3.8'

services:
  # CONTAINER 1: Isolated Environment for Qwen3
  qwen3-service:
    image: ollama/ollama:latest
    container_name: model-qwen3-0.6b
    ports:
      - "11434:11434"
    volumes:
      - qwen3_storage:/root/.ollama
    environment:
      - OLLAMA_HOST=0.0.0.0
    restart: unless-stopped

  # CONTAINER 2: Isolated Environment for Llama3
  llama3-service:
    image: ollama/ollama:latest
    container_name: model-llama3
    ports:
      - "11435:11434" # Maps internal 11434 to host 11435
    volumes:
      - llama3_storage:/root/.ollama
    environment:
      - OLLAMA_HOST=0.0.0.0
    restart: unless-stopped

volumes:
  qwen3_storage:
    name: storage_model_qwen3
  llama3_storage:
    name: storage_model_llama3
```

---

## 3. Automation Script (`start-models.sh`)

This script spins up the orchestration layer, polls the internal health endpoints until they respond, and silently
initializes the models inside their respective runtimes.

```bash
#!/bin/bash
set -e

echo "🚀 [1/3] Spinning up isolated Docker containers..."
docker compose up -d

echo "⏳ [2/3] Waiting for Ollama API instances to respond..."
until \$(curl --output /dev/null --silent --head --fail http://localhost:11434); do
    printf '.'
    sleep 2
done

until \$(curl --output /dev/null --silent --head --fail http://localhost:11435); do
    printf '.'
    sleep 2
done
echo " Online!"

echo "📥 [3/3] Pulling and initializing LLMs inside respective environments..."

echo "--------------------------------------------------"
echo "📦 Initializing Qwen3 (Container: model-qwen3-0.6b)..."
docker exec -it model-qwen3-0.6b ollama run qwen3:0.6b ""
echo "✅ Qwen3 live on port 11434!"
echo "--------------------------------------------------"

echo "📦 Initializing Llama3 (Container: model-llama3)..."
docker exec -it model-llama3 ollama run llama3 ""
echo "✅ Llama3 live on port 11435!"
echo "--------------------------------------------------"

echo "🎉 Orchestration complete!"
echo "👉 Qwen3 Endpoint:  http://localhost:11434"
echo "👉 Llama3 Endpoint: http://localhost:11435"
```

---

## 4. Execution Workflow

To run this architecture, open your terminal emulator inside the project folder and execute the following commands:

```bash
# Step 1: Grant execution privileges to the script
chmod +x start-models.sh

# Step 2: Execute the initialization sequence
./start-models.sh
```

---

## 5. Verifying Independent Operation

You can verify that the containers operate independently by hitting their individual localized endpoints:

* **Query Qwen3 (Port 11434):**
  ```bash
  curl http://localhost:11434/api/generate -d '{"model": "qwen3:0.6b", "prompt": "Hi", "stream": false}'
  ```
* **Query Llama3 (Port 11435):**
  ```bash
  curl http://localhost:11435/api/generate -d '{"model": "llama3", "prompt": "Hi", "stream": false}'
  ```

## 6. Gateway non-streaming smoke evidence — 2026-11-13

This section covers the host gateway's `POST /v1/inferences` path through native
Ollama `/api/chat`. The direct Generate examples above are separate runtime checks.
The user reported the successful response below on 2026-11-13 (Europe/Rome).
The exact prompt, request command, HTTP status/header capture, gateway bind address,
and cleanup outcome for that request were **not recorded**. The example procedure
below is reproducible guidance, not a transcript of the user's commands.

### Runtime evidence collected afterward

Read-only inspection on the same date found:

| Field | Observation |
| --- | --- |
| Container | `model-qwen3-0.6b`, running |
| Image reference | `ollama/ollama:latest` (mutable tag) |
| Immutable image id | `sha256:910d0d8107b538fb0894e63163eb195de0cc7aefcbc666dc62d3b18f71124592` |
| Repository digest | `ollama/ollama@sha256:910d0d8107b538fb0894e63163eb195de0cc7aefcbc666dc62d3b18f71124592` |
| Container platform | `linux/arm64` |
| Published port | `0.0.0.0:11434` → container `11434/tcp` |
| Readiness/version | `GET http://127.0.0.1:11434/api/version` succeeded; Ollama `0.40.16` |
| Installed model | `GET /api/tags` listed `qwen3:0.6b`, `Q4_K_M` |
| Model digest | `7df6b6e09427a769808717c0a93cadc4ae99ed4eb8bf5ca557c90846becea435` |

These observations identify the runtime available during the later inspection;
they do not establish its exact state at the instant of the user's request.
The inspected port is published on **all host interfaces**, so this evidence does
not satisfy Issue #2's loopback-only exposure requirement. No container was
reconfigured, restarted, stopped, or provisioned while collecting evidence.

### Reproduction procedure

Prerequisites: JDK 25, the checked-in Gradle Wrapper, Docker, available local
ports 8080/11434, and sufficient disk/memory for the model. Initial image/model
downloads require network access. The pinned image below was observed on arm64;
record the corresponding image identity if using another platform. Automated
tests use deterministic fakes and do not require this environment.

From the repository root, create a dedicated smoke container if one is needed:

```sh
docker run --detach --name lig-smoke-ollama \
  --publish 127.0.0.1:11434:11434 \
  --volume lig-smoke-models:/root/.ollama \
  ollama/ollama@sha256:910d0d8107b538fb0894e63163eb195de0cc7aefcbc666dc62d3b18f71124592
```

Do not run this when another service already owns that port or container name.
Use an available loopback port and set the gateway base URL accordingly, or use an
existing instance whose binding has been verified. The container inspected on
2026-11-13 published on all interfaces. The current Compose definition uses
loopback bindings, but each recreated runtime must still be checked with
`docker port` before its evidence is accepted.

Check readiness, provision the development model explicitly, and check its identity:

```sh
curl --fail --silent --show-error http://127.0.0.1:11434/api/version
docker exec lig-smoke-ollama ollama pull qwen3:0.6b
curl --fail --silent --show-error http://127.0.0.1:11434/api/tags
```

Proceed when the version endpoint succeeds and the tags response contains
`qwen3:0.6b`. Record the returned model digest; a mutable tag may resolve differently
in a later run. Pulling is an operator setup action, not gateway behavior.

The configured defaults in [application.properties](../src/main/resources/application.properties)
are `gateway.ollama.base-url=http://localhost:11434` and
`gateway.ollama.models.local-cheap=qwen3:0.6b`. Both are externally overridable.
For example, run the host gateway on loopback in a separate terminal:

```sh
./gradlew bootRun --args='--server.address=127.0.0.1 --gateway.ollama.base-url=http://127.0.0.1:11434'
```

Use the documented example request below. Its `Say hello.` prompt is **not** the
user's exact unrecorded prompt:

```sh
curl --include --header 'Content-Type: application/json' \
  --data '{"model":"local-cheap","input":{"role":"user","content":"Say hello."},"stream":false}' \
  http://127.0.0.1:8080/v1/inferences
```

For future runs, record HTTP 200 and JSON containing a non-blank opaque `id`,
`status: completed`, the logical alias `local-cheap`, an assistant Message with
non-blank content, and a gateway finish reason (`stop`, `length`, or `other`). The
public response must not substitute the physical model name for the alias.
Generated text and ids are nondeterministic: do not assert this example's exact
phrase or id in smoke tests.

### User-observed response

```json
{
  "id": "3db6eb0e-e7b9-4eb8-a51e-268d4f3bc2d2",
  "status": "completed",
  "model": "local-cheap",
  "output": {
    "role": "assistant",
    "content": "Ciao! Sto bene, grazie per la parola. Ciao! 😊"
  },
  "finishReason": "stop"
}
```

This reported result demonstrates the gateway response shape, logical alias,
completed state, non-empty assistant output, and normalized `stop` reason on the
user's live path. It does not prove failure handling or capture the missing HTTP
and exposure evidence. Those failure behaviors are covered separately by
deterministic HTTP-boundary tests.

### Cleanup

Stop the foreground gateway with Ctrl+C. If the dedicated example container was
created for this run, stop and remove only that container:

```sh
docker stop lig-smoke-ollama
docker rm lig-smoke-ollama
```

The named model volume is intentionally retained. Do not apply these cleanup
commands to unrelated containers. These are instructions only: cleanup of the
user's observed run was not recorded or performed by the assistant.

## 7. Containerized gateway checkpoint — 2026-11-16

This checkpoint packages the gateway itself and connects it to Ollama through
Compose service discovery. It is separate from the host-gateway evidence above.
The committed implementation is `a8ee93e` (`feat(docker): run gateway with
Ollama`). Runtime ids, timings, and generated text below are evidence for this
run, not stable assertions for other machines.

### Committed topology

- A Java 25 JDK builder creates the Spring Boot executable JAR.
- A smaller Java 25 JRE image runs `/app/app.jar` as non-root UID `10001`.
- The gateway resolves Ollama as `http://qwen3-service:11434` on the Compose
  network.
- Gateway and Ollama host ports are bound to `127.0.0.1` in the Compose file.
- `OLLAMA_BASE_URL` and `OLLAMA_LOCAL_CHEAP_MODEL` override the local defaults;
  no endpoint, model deployment, or credential is baked into the image.

### User-observed real Ollama path

The user recorded the following health response from the Compose gateway:

```json
{"groups":["liveness","readiness"],"status":"UP"}
```

The request used the logical alias `local-cheap`, one user Message with content
`Say hello.`, and `stream: false`. It returned HTTP 200:

```json
{
  "id": "4e828a22-c95b-44c1-88f4-136d40ed4061",
  "status": "completed",
  "model": "local-cheap",
  "output": {
    "role": "assistant",
    "content": "Hello! How can I assist you today? 😊"
  },
  "finishReason": "stop"
}
```

The id and generated text are nondeterministic. A future smoke run should assert
the status, logical alias, assistant role, non-blank output, and gateway finish
reason rather than those exact values.

The user then stopped the idle gateway through Compose. Compose reported 2.6
seconds and the shell command took 2.979 seconds. Spring logged graceful-shutdown
commencement and completion about 19 milliseconds apart, without a shutdown
error.

### Independent verification of the committed image

The exact committed files were independently checked on the same date:

| Check | Observation |
| --- | --- |
| Automated verification | 69 tests passed; Gradle build, Compose validation, and image build succeeded |
| Image | `docker-gateway-service:latest` |
| Image id | `sha256:1f558709b6506357cde814e0b8434689176ddc32b47a16114b7edae317862981` |
| Platform and size | `linux/arm64`; 143,507,123 bytes |
| Runtime identity | `app:app`; UID `10001`; working directory `/app` |
| Entrypoint | `java -jar /app/app.jar` |
| Startup | Actuator reached `UP` in 2.38 seconds |
| Provider unavailable | Inference returned 503 with `PROVIDER_UNAVAILABLE`; gateway health remained `UP` |
| Recovery | The same gateway returned 200 after an isolated deterministic provider became available |
| Configuration | External provider URL and physical-model overrides reached the native `/api/chat` request |
| API description | OpenAPI 3.1.0 remained available |
| Shutdown | 2.4 seconds; exit 143; `OOMKilled=false`; Spring logged `Graceful shutdown complete` |
| Cleanup | The temporary verification container was removed |

The deterministic provider used for the independent failure/recovery check ran
on the host. It proves the container's configuration, failure isolation, and
recovery behavior, but it does **not** complete the engineering roadmap's later
containerized-mock comparison.

### Reproduce the Compose checkpoint

From the repository root, validate and build the topology:

```sh
docker compose -f docker/docker-compose.yaml config
docker compose -f docker/docker-compose.yaml build gateway-service
docker compose -f docker/docker-compose.yaml up -d qwen3-service gateway-service
```

On a fresh model volume, provision the model as an operator action and wait for
Ollama readiness:

```sh
docker exec model-qwen3-0.6b ollama pull qwen3:0.6b
until curl --silent --fail http://127.0.0.1:11434/api/tags >/dev/null; do
  sleep 1
done
```

Verify the effective loopback binding and gateway health:

```sh
docker port model-qwen3-0.6b 11434/tcp
curl --fail http://127.0.0.1:8080/actuator/health
```

The port command must report `127.0.0.1:11434`. Exercise the public contract:

```sh
curl --include --header 'Content-Type: application/json' \
  --data '{"model":"local-cheap","input":{"role":"user","content":"Say hello."},"stream":false}' \
  http://127.0.0.1:8080/v1/inferences
```

Verify failure isolation and recovery without restarting the gateway:

```sh
docker compose -f docker/docker-compose.yaml stop qwen3-service
curl --fail http://127.0.0.1:8080/actuator/health
# Repeat the inference request and expect 503 PROVIDER_UNAVAILABLE.

docker compose -f docker/docker-compose.yaml start qwen3-service
until curl --silent --fail http://127.0.0.1:11434/api/tags >/dev/null; do
  sleep 1
done
# Repeat the same inference request and expect HTTP 200.
```

Record predictable shutdown and final state:

```sh
time docker compose -f docker/docker-compose.yaml stop gateway-service
docker compose -f docker/docker-compose.yaml logs gateway-service
docker inspect gateway-service \
  --format 'exit={{.State.ExitCode}} oomKilled={{.State.OOMKilled}}'
```

Exit 143 is the normal result of Docker delivering SIGTERM. The logs must show
graceful shutdown completion and `oomKilled` must be `false`.

Clean up the Compose resources without deleting the named model volumes:

```sh
docker compose -f docker/docker-compose.yaml down
```

Do not add `--volumes` unless deleting downloaded models is intentional.

### Remaining roadmap work

The real Ollama happy path and the gateway container lifecycle are demonstrated.
Before declaring the roadmap's containerization stage complete, run the same
contract and lifecycle comparison against a deterministic mock running in its
own container and record the local-versus-container results.
