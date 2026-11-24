// Small local load test for POST /v1/inferences.
// Run: k6 run scripts/loadtest.js
// Env overrides: BASE_URL, VUS, DURATION.
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const VUS = Number(__ENV.VUS || 5);
const DURATION = __ENV.DURATION || '20s';

export const options = {
  vus: VUS,
  duration: DURATION,
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
  },
};

// Same deterministic request for every iteration.
const payload = JSON.stringify({
  model: 'local-cheap',
  input: { role: 'user', content: 'hello' },
  stream: false,
});

const params = {
  headers: { 'Content-Type': 'application/json' },
  tags: { name: 'POST /v1/inferences' },
};

export default function () {
  const res = http.post(`${BASE_URL}/v1/inferences`, payload, params);
  const body = res.json();

  check(res, {
    'status is 200': (r) => r.status === 200,
    'content is mock': () => body.output && body.output.content === 'fixed mock response',
    'finish reason is stop': () => body.finishReason === 'stop',
  });

  // Small pause so 5 VUs do not saturate the local machine.
  sleep(0.2);
}
