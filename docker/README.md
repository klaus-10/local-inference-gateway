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
