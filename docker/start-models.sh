#!/bin/bash

# Interrompe lo script in caso di errore
set -e

echo "🚀 [1/3] Avvio dei container Docker in background..."
docker compose up -d

echo "⏳ [2/3] Attesa che i servizi Ollama siano pronti..."
# Attende che l'API di Qwen risponda con uno stato HTTP 200
until $(curl --output /dev/null --silent --head --fail http://localhost:11434); do
    printf '.'
    sleep 2
done

# Attende che l'API di Llama risponda con uno stato HTTP 200
until $(curl --output /dev/null --silent --head --fail http://localhost:11435); do
    printf '.'
    sleep 2
done
echo " Online!"

echo "📥 [3/3] Download e inizializzazione dei modelli LLM..."

echo "--------------------------------------------------"
echo "📦 Inizializzazione Qwen3 (Container: model-qwen3-0.6b)..."
docker exec -it model-qwen3-0.6b ollama run qwen3:0.6b ""
echo "✅ Qwen3 pronto sulla porta 11434!"
echo "--------------------------------------------------"

echo "📦 Inizializzazione Llama3 (Container: model-llama3)..."
docker exec -it model-llama3 ollama run llama3 ""
echo "✅ Llama3 pronto sulla porta 11435!"
echo "--------------------------------------------------"

echo "🎉 Configurazione completata con successo!"
echo "👉 Qwen3 API:  http://localhost:11434"
echo "👉 Llama3 API: http://localhost:11435"
