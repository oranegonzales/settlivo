import http from "k6/http";
import { check, sleep } from "k6";
import { Trend } from "k6/metrics";

const completionTime = new Trend("saga_completion_time", true);
const baseUrl = __ENV.BASE_URL || "http://localhost:8080";

export const options = {
  scenarios: {
    saga_load: {
      executor: "ramping-vus",
      startVUs: 1,
      stages: [
        { duration: "20s", target: 5 },
        { duration: "40s", target: 10 },
        { duration: "20s", target: 0 }
      ]
    }
  },
  thresholds: {
    http_req_failed: ["rate<0.02"],
    http_req_duration: ["p(95)<1000"],
    saga_completion_time: ["p(95)<15000"]
  }
};

export default function () {
  const startedAt = Date.now();
  const requestId = uuid();
  const payload = JSON.stringify({
    accountId: uuid(),
    amount: "125.50",
    currency: "JMD",
    destinationToken: "demo_load_wallet",
    provider: "sandbox-bank"
  });
  const response = http.post(`${baseUrl}/api/v1/sagas`, payload, {
    headers: {
      "Content-Type": "application/json",
      "Idempotency-Key": `load-${requestId}`
    }
  });
  const accepted = check(response, {
    "saga accepted": (result) => result.status === 202,
    "saga id returned": (result) => Boolean(result.json("id"))
  });
  if (!accepted) {
    return;
  }

  const sagaId = response.json("id");
  for (let attempt = 0; attempt < 20; attempt += 1) {
    sleep(0.5);
    const query = http.get(`${baseUrl}/api/v1/sagas/${sagaId}`);
    const status = query.json("status");
    if (["SETTLED", "COMPENSATED", "FAILED", "MANUAL_REVIEW"].includes(status)) {
      completionTime.add(Date.now() - startedAt);
      check(query, { "saga reached a terminal state": () => true });
      return;
    }
  }
  check(null, { "saga reached a terminal state": () => false });
}

function uuid() {
  return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, (character) => {
    const value = Math.floor(Math.random() * 16);
    const digit = character === "x" ? value : (value & 0x3) | 0x8;
    return digit.toString(16);
  });
}
