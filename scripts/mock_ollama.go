// Command mock_ollama runs a deterministic local stand-in for Ollama's chat API.
// It exists so load tests can exercise the gateway without a real model.
package main

import (
	"encoding/json" // encode the fixed response as JSON
	"io"            // drain the request body and cap its size
	"log"           // startup and fatal messages
	"net/http"      // HTTP server, router, and status constants
	"os"            // read environment variables
	"strconv"       // convert strings to and from numbers
	"time"          // delay support and server timeouts
)

// chatMessage is one Ollama-style chat message.
type chatMessage struct {
	Role    string `json:"role"`    // "assistant"
	Content string `json:"content"` // fixed response text
}

// chatResponse is the subset of Ollama's response the gateway validates.
type chatResponse struct {
	Model      string      `json:"model"`       // logical model name
	Message    chatMessage `json:"message"`     // assistant message
	Done       bool        `json:"done"`        // must be true
	DoneReason string      `json:"done_reason"` // must be nonblank
}

func main() {
	// Listen address. Override with MOCK_ADDR.
	addr := envString("MOCK_ADDR", "127.0.0.1:18081")
	// Optional fixed delay in milliseconds. Zero means no delay.
	delayMS := envInt("MOCK_DELAY_MS", 0)
	// Response status. 200 is success; other values simulate a provider failure.
	status := envInt("MOCK_STATUS", http.StatusOK)

	// A ServeMux routes request paths to handler functions.
	mux := http.NewServeMux()

	// Health endpoint for checking that the stub itself is up.
	mux.HandleFunc("/health", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet { // only GET is allowed
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return // stop the handler after writing the error
		}
		w.WriteHeader(http.StatusOK)   // send 200
		_, _ = w.Write([]byte("ok\n")) // write a small plain-text body
	})

	// Ollama-compatible chat endpoint. The gateway calls this path.
	mux.HandleFunc("/api/chat", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost { // Ollama chat uses POST
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		// Drain the body so HTTP keep-alive can reuse the connection.
		// LimitReader caps the read at 1 MiB; Discard throws the bytes away.
		_, _ = io.Copy(io.Discard, io.LimitReader(r.Body, 1<<20))
		_ = r.Body.Close() // release the request body

		if delayMS > 0 { // optional slow-backend mode
			// Sleep only this request's goroutine, not the whole server.
			time.Sleep(time.Duration(delayMS) * time.Millisecond)
		}
		if status != http.StatusOK { // optional failure mode
			writeJSON(w, status, map[string]string{"error": "mock failure"})
			return
		}
		// Fixed success response. These values satisfy the gateway's adapter checks.
		writeJSON(w, http.StatusOK, chatResponse{
			Model:      "local-cheap",
			Message:    chatMessage{Role: "assistant", Content: "fixed mock response"},
			Done:       true,
			DoneReason: "stop",
		})
	})

	// Server configuration. ListenAndServe blocks until the process stops.
	server := &http.Server{
		Addr:              addr,             // listen address
		Handler:           mux,              // route table
		ReadHeaderTimeout: 5 * time.Second,  // cap slow header reads
		IdleTimeout:       60 * time.Second, // keep-alive idle limit
	}

	log.Printf("mock Ollama listening on http://%s delay=%dms status=%d", addr, delayMS, status)
	if err := server.ListenAndServe(); err != nil && err != http.ErrServerClosed {
		log.Fatal(err) // real startup failure
	}
}

// writeJSON marshals value and writes it with an explicit Content-Length.
func writeJSON(w http.ResponseWriter, status int, value any) {
	body, err := json.Marshal(value) // Go value -> JSON bytes
	if err != nil {
		http.Error(w, "failed to encode response", http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Content-Length", strconv.Itoa(len(body))) // avoid chunked encoding
	w.WriteHeader(status)
	_, _ = w.Write(body)
}

// envString returns the named environment variable or fallback when unset.
func envString(name, fallback string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fallback
}

// envInt parses the named environment variable as an int, or returns fallback.
func envInt(name string, fallback int) int {
	value := os.Getenv(name)
	if value == "" {
		return fallback
	}
	parsed, err := strconv.Atoi(value)
	if err != nil {
		log.Fatalf("%s must be an integer: %v", name, err)
	}
	return parsed
}
