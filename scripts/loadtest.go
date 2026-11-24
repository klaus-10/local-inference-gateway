// Command loadtest runs a small fixed-workload load test against the gateway.
//
// k6 test scripts are JavaScript. This is a standalone Go equivalent for
// learning and local use; it does not replace k6 in the project's load-testing
// plan.
package main

// Only the standard library is imported, so this tool compiles as a single
// file without a go.mod or third-party dependencies.
import (
	"bytes"         // bytes.NewReader turns the encoded JSON payload into an io.Reader.
	"context"       // context carries Ctrl-C cancellation into in-flight HTTP requests.
	"encoding/json" // json.Marshal/Unmarshal convert between Go values and JSON.
	"flag"          // flag defines and parses command-line options such as -vus.
	"fmt"           // fmt prints progress and the final summary.
	"io"            // io.ReadAll and io.LimitReader read the response body safely.
	"math"          // math.Ceil computes the nearest-rank percentile index.
	"net/http"      // net/http supplies the client, request, and connection pool.
	"os"            // os.Exit, os.Stderr, os.MkdirAll, and os.WriteFile.
	"os/signal"     // signal.NotifyContext turns SIGINT/SIGTERM into cancellation.
	"path/filepath" // filepath.Join and filepath.Dir build portable output paths.
	"sort"          // sort.Float64s orders latencies before percentile lookup.
	"sync"          // sync.WaitGroup and sync.Mutex coordinate the worker goroutines.
	"sync/atomic"   // atomic.Int64 counts completed requests without a lock.
	"syscall"       // syscall.SIGTERM lets the tool stop cleanly when asked.
	"time"          // time.Duration, timers, tickers, and timestamps.
)

// chatMessage mirrors one message in the gateway's chat-style input/output.
type chatMessage struct {
	Role    string `json:"role"`    // "user" in the request, "assistant" in the reply.
	Content string `json:"content"` // Text sent to or returned by the model.
}

// inferenceRequest is the JSON body sent to POST /v1/inferences.
type inferenceRequest struct {
	Model  string      `json:"model"`  // Logical model name the gateway routes.
	Input  chatMessage `json:"input"`  // Single chat message used by this test.
	Stream bool        `json:"stream"` // false keeps the response one JSON document.
}

// inferenceResponse is the subset of the gateway reply this tool checks.
type inferenceResponse struct {
	Output       chatMessage `json:"output"`       // Generated message.
	FinishReason string      `json:"finishReason"` // "stop" for a completed generation.
}

// result records what one HTTP attempt produced.
type result struct {
	latency   time.Duration // Time spent in client.Do, from send to response headers.
	status    int           // HTTP status code; 0 when no response arrived.
	err       error         // Transport or decode error; nil on success.
	statusOK  bool          // True when the status is exactly 200.
	contentOK bool          // True when output.content matched the expected value.
	finishOK  bool          // True when finishReason matched the expected value.
}

// latencyStats is the latency block written to JSON.
type latencyStats struct {
	Min  float64 `json:"min"`  // Fastest request, in milliseconds.
	Mean float64 `json:"mean"` // Arithmetic average, in milliseconds.
	P50  float64 `json:"p50"`  // Median, in milliseconds.
	P90  float64 `json:"p90"`  // 90th percentile, in milliseconds.
	P95  float64 `json:"p95"`  // 95th percentile, in milliseconds.
	P99  float64 `json:"p99"`  // 99th percentile, in milliseconds.
	Max  float64 `json:"max"`  // Slowest request, in milliseconds.
}

// summary is the complete machine-readable report for one run.
type summary struct {
	Timestamp       string         `json:"timestamp"`         // Run start time in RFC 3339 format.
	URL             string         `json:"url"`               // Endpoint that was exercised.
	VUs             int            `json:"vus"`               // Number of concurrent workers.
	Duration        string         `json:"duration"`          // Requested test duration as text.
	PauseMS         int64          `json:"pause_ms"`          // Delay between requests per worker.
	Model           string         `json:"model"`             // Logical model sent in each request.
	Content         string         `json:"content"`           // Input text sent in each request.
	Requests        int            `json:"requests"`          // Number of attempts that finished.
	Rate            float64        `json:"rate_per_second"`   // Completed attempts divided by elapsed time.
	ElapsedSeconds  float64        `json:"elapsed_seconds"`   // Actual wall-clock run time.
	Failed          int            `json:"failed"`            // Attempts with a non-200 status or an error.
	ChecksTotal     int            `json:"checks_total"`      // Status, content, and finish checks per attempt.
	ChecksSucceeded int            `json:"checks_succeeded"`  // Checks that passed.
	ChecksFailed    int            `json:"checks_failed"`     // Checks that did not pass.
	LatencyMS       latencyStats   `json:"latency_ms"`        // Latency distribution in milliseconds.
	Statuses        map[int]int    `json:"statuses"`          // HTTP status code to occurrence count.
	Errors          map[string]int `json:"errors,omitempty"`  // Error text to occurrence count.
	MaxFailRate     float64        `json:"max_fail_rate"`     // Allowed failed-attempt fraction.
	MaxP95MS        float64        `json:"max_p95_ms"`        // Allowed p95 latency in milliseconds.
	ThresholdsPass  bool           `json:"thresholds_passed"` // True when both thresholds pass.
}

func main() {
	// run returns 0 for success, 1 for failed thresholds, and 2 for usage or
	// setup errors; os.Exit hands that value to the shell.
	os.Exit(run())
}

func run() int {
	// Define every option with a default. flag.String/Int/Duration/Float64
	// return pointers, which is why the values below are read as *url, *vus, etc.
	url := flag.String("url", "http://127.0.0.1:8080/v1/inferences", "gateway endpoint")
	vus := flag.Int("vus", 5, "concurrent virtual users")
	duration := flag.Duration("duration", 20*time.Second, "test duration")
	pause := flag.Duration("pause", 200*time.Millisecond, "pause between requests per VU")
	model := flag.String("model", "local-cheap", "logical model")
	content := flag.String("content", "hello", "input content")
	expectContent := flag.String("expect-content", "fixed mock response", "expected output content")
	expectFinish := flag.String("expect-finish", "stop", "expected finish reason")
	timeout := flag.Duration("timeout", 30*time.Second, "per-request timeout")
	summaryPath := flag.String("summary", "", "summary JSON path")
	maxFailRate := flag.Float64("max-fail-rate", 0.01, "maximum failed request rate")
	maxP95 := flag.Duration("max-p95", 500*time.Millisecond, "maximum p95 latency")
	flag.Parse() // Parse os.Args and fill in the pointers defined above.

	// Reject nonsensical workloads before starting any goroutines. Each error
	// message goes to stderr and returns exit code 2.
	if *vus < 1 {
		fmt.Fprintln(os.Stderr, "vus must be at least 1")
		return 2
	}
	if *duration <= 0 {
		fmt.Fprintln(os.Stderr, "duration must be positive")
		return 2
	}
	if *pause < 0 {
		fmt.Fprintln(os.Stderr, "pause must not be negative")
		return 2
	}
	if *summaryPath == "" {
		// Default to a timestamped file so successive runs do not overwrite
		// each other; the layout string is Go's reference-time format.
		*summaryPath = filepath.Join("build", "loadtest", "go-summary-"+time.Now().Format("20060102T150405")+".json")
	}

	// Build the request body once. Every worker reuses the same immutable
	// byte slice, which avoids repeated JSON encoding during the run.
	payload, err := json.Marshal(inferenceRequest{
		Model:  *model,
		Input:  chatMessage{Role: "user", Content: *content},
		Stream: false,
	})
	if err != nil {
		fmt.Fprintf(os.Stderr, "encode request: %v\n", err)
		return 2
	}

	// A shared transport keeps idle TCP connections alive between requests.
	// Without this, each request could pay for a new connection handshake.
	transport := &http.Transport{
		Proxy:               http.ProxyFromEnvironment, // Honor HTTP_PROXY/HTTPS_PROXY if set.
		MaxIdleConns:        100,                       // Total idle connections kept across hosts.
		MaxIdleConnsPerHost: 100,                       // Idle connections kept for this endpoint.
		MaxConnsPerHost:     100,                       // Hard cap on simultaneous connections per host.
		IdleConnTimeout:     90 * time.Second,          // Drop idle connections after this long.
		TLSHandshakeTimeout: 10 * time.Second,          // Fail slow TLS handshakes.
	}
	defer transport.CloseIdleConnections() // Release pooled sockets when run returns.
	client := &http.Client{Transport: transport, Timeout: *timeout}

	// NotifyContext returns a context canceled by Ctrl-C or SIGTERM. Workers
	// check ctx.Err(), and in-flight requests receive the cancellation too.
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop() // Restore the default signal behavior when run returns.

	start := time.Now()              // Reference point for elapsed time and the deadline.
	deadline := start.Add(*duration) // Absolute time when workers should stop starting work.
	var wg sync.WaitGroup            // Tracks how many worker goroutines are still running.
	var mu sync.Mutex                // Guards appends to the shared results slice.
	// Preallocate an approximate upper bound on attempts. The extra millisecond
	// prevents division by zero when -pause is 0.
	results := make([]result, 0, *vus*int(*duration/(*pause+time.Millisecond))+1)
	var completed atomic.Int64 // Updated by every worker for the progress line.

	// done lets the progress goroutine exit after workers finish.
	done := make(chan struct{})
	go func() {
		ticker := time.NewTicker(time.Second) // Fire once per second.
		defer ticker.Stop()                   // Stop the ticker when this goroutine returns.
		for {
			select {
			case <-ticker.C:
				// time.Since(start) is the elapsed run time; Load reads the atomic count.
				fmt.Printf("running %s, %d requests\n", time.Since(start).Round(time.Second), completed.Load())
			case <-done:
				return // Main closed done after wg.Wait().
			}
		}
	}()

	// Spawn exactly -vus workers. Each worker runs the same loop independently;
	// the Go scheduler multiplexes them onto OS threads.
	for i := 0; i < *vus; i++ {
		wg.Add(1) // Count this worker before starting it.
		go func() {
			defer wg.Done() // Decrement the counter even if the worker panics.
			for {
				// Stop starting new work when interrupted or past the deadline.
				if ctx.Err() != nil || !time.Now().Before(deadline) {
					return
				}

				// Perform one HTTP attempt and keep its measurements.
				r := doRequest(ctx, client, *url, payload, *expectContent, *expectFinish)
				mu.Lock()                    // Only one worker may append at a time.
				results = append(results, r) // Record the attempt.
				mu.Unlock()                  // Release the slice for other workers.
				completed.Add(1)             // Advance the progress counter.

				// Do not sleep past the deadline; cap the pause to the time left.
				remaining := time.Until(deadline)
				if remaining <= 0 {
					return
				}
				wait := *pause
				if wait > remaining {
					wait = remaining
				}
				// time.After allocates a timer; this is fine for a small local
				// tool, and the select also wakes immediately on cancellation.
				select {
				case <-ctx.Done():
					return
				case <-time.After(wait):
				}
			}
		}()
	}

	wg.Wait()                    // Block until every worker has returned.
	close(done)                  // Tell the progress goroutine to stop.
	elapsed := time.Since(start) // Actual wall-clock duration of the run.

	// Workers are gone, but copying under the same mutex keeps the pattern
	// obvious and avoids sharing the slice with the summarizer.
	mu.Lock()
	resultsCopy := append([]result(nil), results...)
	mu.Unlock()

	// Turn raw attempts into counts, percentiles, and threshold results.
	s := summarize(resultsCopy, elapsed, *url, *vus, *duration, *pause, *model, *content,
		*expectContent, *expectFinish, *maxFailRate, *maxP95)
	s.Timestamp = start.Format(time.RFC3339) // Record when the run began, not when it ended.

	printSummary(s) // Human-readable report for the terminal.
	if err := writeSummary(*summaryPath, s); err != nil {
		fmt.Fprintf(os.Stderr, "write summary: %v\n", err)
		return 2
	}
	fmt.Printf("summary: %s\n", *summaryPath) // Show where the JSON was written.

	if !s.ThresholdsPass {
		return 1 // The run completed, but it violated the configured limits.
	}
	return 0 // Success.
}

// doRequest performs one POST and records latency, status, errors, and checks.
func doRequest(ctx context.Context, client *http.Client, url string, payload []byte, expectContent, expectFinish string) result {
	// NewRequestWithContext attaches cancellation to this specific request.
	// bytes.NewReader exposes the payload as the request body without copying it.
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, url, bytes.NewReader(payload))
	if err != nil {
		return result{err: err} // Request construction failed; no latency to record.
	}
	req.Header.Set("Content-Type", "application/json") // Tell the server the body is JSON.

	start := time.Now()          // Begin timing just before the network call.
	resp, err := client.Do(req)  // Send the request and wait for response headers.
	latency := time.Since(start) // Duration includes connection setup and server time.
	if err != nil {
		return result{latency: latency, err: err} // DNS, connect, timeout, or cancellation error.
	}
	defer resp.Body.Close() // Always release the response body.

	// Read at most 1 MiB so an unexpectedly large response cannot exhaust memory.
	body, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return result{latency: latency, status: resp.StatusCode, err: err}
	}

	r := result{
		latency:  latency,                          // Measured around client.Do.
		status:   resp.StatusCode,                  // Preserve the code for the summary.
		statusOK: resp.StatusCode == http.StatusOK, // Only 200 counts as success.
	}
	if !r.statusOK {
		return r // A non-200 body is not decoded; the status check already failed.
	}

	var out inferenceResponse
	if err := json.Unmarshal(body, &out); err != nil {
		r.err = fmt.Errorf("decode response: %w", err) // Wrap the cause for the error map.
		return r
	}
	// An empty expected value disables that check; otherwise compare exactly.
	r.contentOK = expectContent == "" || out.Output.Content == expectContent
	r.finishOK = expectFinish == "" || out.FinishReason == expectFinish
	return r
}

// summarize converts raw attempts into the report written to JSON and stdout.
func summarize(results []result, elapsed time.Duration, url string, vus int, duration, pause time.Duration,
	model, content, expectContent, expectFinish string, maxFailRate float64, maxP95 time.Duration) summary {
	// Start with the static run configuration. Maps must be allocated before
	// writing to them.
	s := summary{
		URL:            url,
		VUs:            vus,
		Duration:       duration.String(),
		PauseMS:        pause.Milliseconds(),
		Model:          model,
		Content:        content,
		Requests:       len(results),
		ElapsedSeconds: elapsed.Seconds(),
		Statuses:       make(map[int]int),
		Errors:         make(map[string]int),
		MaxFailRate:    maxFailRate,
		MaxP95MS:       float64(maxP95) / float64(time.Millisecond),
	}
	if elapsed > 0 {
		s.Rate = float64(len(results)) / elapsed.Seconds() // Completed attempts per second.
	}

	// Collect latencies separately so they can be sorted for percentiles.
	latencies := make([]float64, 0, len(results))
	for _, r := range results {
		s.Statuses[r.status]++ // Count each status code, including 0 for transport failures.
		if r.err != nil {
			s.Errors[r.err.Error()]++ // Group identical error strings together.
		}
		if !r.statusOK || r.err != nil {
			s.Failed++ // A decode error on a 200 response still counts as failed.
		}
		// Three checks per attempt: status, content, and finish reason.
		if r.statusOK {
			s.ChecksSucceeded++
		}
		if r.contentOK {
			s.ChecksSucceeded++
		}
		if r.finishOK {
			s.ChecksSucceeded++
		}
		if r.latency > 0 {
			// Skip requests that failed before the timer started.
			latencies = append(latencies, float64(r.latency)/float64(time.Millisecond))
		}
	}
	s.ChecksTotal = len(results) * 3
	s.ChecksFailed = s.ChecksTotal - s.ChecksSucceeded
	s.LatencyMS = latencySummary(latencies)

	failureRate := 0.0
	if len(results) > 0 {
		failureRate = float64(s.Failed) / float64(len(results))
	}
	// Both limits must hold, and at least one request must have completed.
	s.ThresholdsPass = s.Requests > 0 && failureRate <= maxFailRate && s.LatencyMS.P95 <= s.MaxP95MS
	if len(s.Errors) == 0 {
		s.Errors = nil // Let omitempty drop the field when there were no errors.
	}
	return s
}

// latencySummary sorts values and computes min, mean, and percentiles.
func latencySummary(values []float64) latencyStats {
	if len(values) == 0 {
		return latencyStats{} // All fields stay at their zero value.
	}
	sort.Float64s(values) // Sort in place; the slice belongs to this function.
	var sum float64
	for _, v := range values {
		sum += v // Accumulate for the mean.
	}
	return latencyStats{
		Min:  values[0],
		Mean: sum / float64(len(values)),
		P50:  percentile(values, 50),
		P90:  percentile(values, 90),
		P95:  percentile(values, 95),
		P99:  percentile(values, 99),
		Max:  values[len(values)-1],
	}
}

// percentile uses the nearest-rank method, not interpolation.
func percentile(sorted []float64, p float64) float64 {
	if len(sorted) == 0 {
		return 0
	}
	if p <= 0 {
		return sorted[0] // The minimum.
	}
	if p >= 100 {
		return sorted[len(sorted)-1] // The maximum.
	}
	// Nearest rank: ceil(p/100 * n) - 1 converts a percentile to a 0-based index.
	idx := int(math.Ceil(p/100*float64(len(sorted)))) - 1
	if idx < 0 {
		idx = 0 // Clamp for very small slices.
	}
	if idx >= len(sorted) {
		idx = len(sorted) - 1 // Clamp for rounding at the high end.
	}
	return sorted[idx]
}

// printSummary writes the terminal report.
func printSummary(s summary) {
	fmt.Println() // Blank line separates progress output from the report.
	fmt.Printf("requests: %d in %.2fs (%.2f/s)\n", s.Requests, s.ElapsedSeconds, s.Rate)
	fmt.Printf("failed:   %d (%.2f%%)\n", s.Failed, failedRate(s)*100)
	fmt.Printf("checks:   %d/%d passed\n", s.ChecksSucceeded, s.ChecksTotal)
	fmt.Printf("latency:  min %.2fms  mean %.2fms  p50 %.2fms  p90 %.2fms  p95 %.2fms  p99 %.2fms  max %.2fms\n",
		s.LatencyMS.Min, s.LatencyMS.Mean, s.LatencyMS.P50, s.LatencyMS.P90,
		s.LatencyMS.P95, s.LatencyMS.P99, s.LatencyMS.Max)
	fmt.Printf("statuses: %v\n", s.Statuses) // fmt sorts map keys, so output is stable.
	if len(s.Errors) > 0 {
		fmt.Printf("errors:   %v\n", s.Errors)
	}
	if s.ThresholdsPass {
		fmt.Println("thresholds: PASS")
	} else {
		fmt.Println("thresholds: FAIL")
	}
}

// failedRate returns the failed fraction and avoids dividing by zero.
func failedRate(s summary) float64 {
	if s.Requests == 0 {
		return 0
	}
	return float64(s.Failed) / float64(s.Requests)
}

// writeSummary creates the parent directory and writes indented JSON with a
// trailing newline.
func writeSummary(path string, s summary) error {
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return err // filepath.Dir("summary.json") is ".", for which MkdirAll is a no-op.
	}
	data, err := json.MarshalIndent(s, "", "  ") // Two-space indentation for readable diffs.
	if err != nil {
		return err
	}
	return os.WriteFile(path, append(data, '\n'), 0o644) // append avoids a second allocation.
}
