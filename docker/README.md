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
existing instance whose binding has been verified. The older Compose example
above publishes on all interfaces; it is not the loopback-only smoke setup.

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
