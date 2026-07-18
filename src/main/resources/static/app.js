const healthDot = document.querySelector("#healthDot");
const healthText = document.querySelector("#healthText");
const form = document.querySelector("#payoutForm");
const submitButton = document.querySelector("#submitButton");
const replayButton = document.querySelector("#replayButton");
const retryButton = document.querySelector("#retryButton");
const currency = document.querySelector("#currency");
const currencyPrefix = document.querySelector("#currencyPrefix");
const emptyState = document.querySelector("#emptyState");
const resultState = document.querySelector("#resultState");
const errorState = document.querySelector("#errorState");
const replayExplanation = document.querySelector("#replayExplanation");

const accountStorageKey = "settlivo-demo-account";
const accountId = localStorage.getItem(accountStorageKey) || crypto.randomUUID();
localStorage.setItem(accountStorageKey, accountId);
document.querySelector("#accountId").textContent = accountId;

let lastSubmission = null;

currency.addEventListener("change", () => {
  currencyPrefix.textContent = currency.value;
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  const payload = {
    accountId,
    amount: Number(document.querySelector("#amount").value).toFixed(2),
    currency: currency.value,
    destinationToken: document.querySelector("#destinationToken").value
  };
  lastSubmission = { payload, key: crypto.randomUUID() };
  await createPayout(lastSubmission);
});

replayButton.addEventListener("click", async () => {
  if (lastSubmission) {
    await createPayout(lastSubmission);
  }
});

retryButton.addEventListener("click", async () => {
  if (lastSubmission) {
    await createPayout(lastSubmission);
  } else {
    await checkHealth();
  }
});

async function createPayout(submission) {
  setBusy(true);
  hideStates();
  try {
    const response = await fetch("/api/v1/payouts", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Idempotency-Key": submission.key
      },
      body: JSON.stringify(submission.payload)
    });

    const body = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new ApiError(body.title || "Request failed", body.detail || `HTTP ${response.status}`);
    }

    renderReceipt(body, response);
    markServiceUp();
  } catch (error) {
    renderError(error);
    if (error instanceof TypeError) {
      markServiceDown("Service unavailable");
    }
  } finally {
    setBusy(false);
  }
}

function renderReceipt(body, response) {
  resultState.hidden = false;
  document.querySelector("#statusBadge").textContent = body.status;
  document.querySelector("#httpStatus").textContent = `${response.status} ${response.statusText}`;
  document.querySelector("#resultId").textContent = body.id;
  document.querySelector("#resultAmount").textContent = `${body.currency} ${body.amount}`;
  document.querySelector("#resultCreated").textContent = new Date(body.createdAt).toLocaleString();
  document.querySelector("#resultReplay").textContent = body.idempotencyReplayed
    ? "Replay — existing payout returned"
    : "First request — payout created";
  document.querySelector("#resultCorrelation").textContent = response.headers.get("X-Correlation-ID") || "not supplied";
  replayExplanation.hidden = !body.idempotencyReplayed;
}

function renderError(error) {
  errorState.hidden = false;
  document.querySelector("#errorTitle").textContent = error.title || "Could not reach Settlivo";
  document.querySelector("#errorDetail").textContent = error.message || "The service may still be waking up. Retry shortly.";
}

function hideStates() {
  emptyState.hidden = true;
  resultState.hidden = true;
  errorState.hidden = true;
  replayExplanation.hidden = true;
}

function setBusy(busy) {
  submitButton.disabled = busy;
  replayButton.disabled = busy;
  submitButton.firstChild.textContent = busy ? "Sending payout " : "Submit payout ";
}

async function checkHealth() {
  healthDot.className = "health-dot checking";
  healthText.textContent = "Connecting";

  for (let attempt = 0; attempt < 4; attempt += 1) {
    try {
      const response = await fetch("/actuator/health", { cache: "no-store" });
      if (response.ok) {
        markServiceUp();
        return;
      }
    } catch (_) {
      // Free services can take time to wake; the next attempt provides a clean retry.
    }
    healthText.textContent = attempt === 0 ? "Waking service" : `Waking service · ${attempt + 1}/4`;
    await delay(1200 * (attempt + 1));
  }

  markServiceDown("Retry when ready");
}

function markServiceUp() {
  healthDot.className = "health-dot up";
  healthText.textContent = "API operational";
}

function markServiceDown(message) {
  healthDot.className = "health-dot down";
  healthText.textContent = message;
}

function delay(milliseconds) {
  return new Promise((resolve) => setTimeout(resolve, milliseconds));
}

class ApiError extends Error {
  constructor(title, message) {
    super(message);
    this.title = title;
  }
}

checkHealth();
