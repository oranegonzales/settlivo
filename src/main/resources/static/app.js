const form = document.querySelector("#sagaForm");
const submitButton = document.querySelector("#submitButton");
const replayButton = document.querySelector("#replayButton");
const refreshButton = document.querySelector("#refreshButton");
const retryButton = document.querySelector("#retryButton");
const currency = document.querySelector("#currency");
const provider = document.querySelector("#provider");
const destinationToken = document.querySelector("#destinationToken");
const currencyPrefix = document.querySelector("#currencyPrefix");
const emptyState = document.querySelector("#emptyState");
const resultState = document.querySelector("#resultState");
const errorState = document.querySelector("#errorState");
const replayExplanation = document.querySelector("#replayExplanation");
const chaosForm = document.querySelector("#chaosForm");
const resetChaosButton = document.querySelector("#resetChaosButton");
const refreshDeadLetters = document.querySelector("#refreshDeadLetters");
const receiptStatus = document.querySelector("#receiptStatus");

const accountStorageKey = "settlivo-account-reference";
const accountId = localStorage.getItem(accountStorageKey) || crypto.randomUUID();
localStorage.setItem(accountStorageKey, accountId);
document.querySelector("#accountId").textContent = accountId;

const terminalStatuses = new Set(["SETTLED", "COMPENSATED", "FAILED", "MANUAL_REVIEW"]);
const providerLabels = new Map([
  ["sandbox-bank", "Northstar Bank"],
  ["sandbox-wallet", "Orbit Wallet"],
  ["sandbox-card", "Atlas Card Network"]
]);
const providerDestinations = new Map([
  ["sandbox-bank", [
    ["demo_bank_primary", "Bank account ending 7316"],
    ["demo_bank_reserve", "Bank account ending 4821"],
    ["demo_bank_business", "Bank account ending 9054"]
  ]],
  ["sandbox-wallet", [
    ["demo_mobile_wallet", "Mobile wallet ending 2048"],
    ["demo_mobile_secondary", "Mobile wallet ending 7712"],
    ["demo_merchant_wallet", "Merchant wallet ending 3094"]
  ]],
  ["sandbox-card", [
    ["demo_card_virtual", "Virtual card ending 4082"],
    ["demo_card_debit", "Debit card ending 1187"],
    ["demo_card_prepaid", "Prepaid card ending 6405"]
  ]]
]);
let lastSubmission = null;
let currentSagaId = null;
let polling = false;

currency.addEventListener("change", () => {
  currencyPrefix.textContent = currency.value;
});

provider.addEventListener("change", async () => {
  renderDestinationOptions();
  await loadChaosProfile();
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  const payload = {
    accountId,
    amount: Number(document.querySelector("#amount").value).toFixed(2),
    currency: currency.value,
    destinationToken: destinationToken.value,
    provider: provider.value
  };
  lastSubmission = { payload, key: crypto.randomUUID() };
  await createSaga(lastSubmission);
});

replayButton.addEventListener("click", async () => {
  if (lastSubmission) {
    await createSaga(lastSubmission);
  }
});

refreshButton.addEventListener("click", async () => {
  if (currentSagaId) {
    await loadSaga(currentSagaId);
  }
});

retryButton.addEventListener("click", async () => {
  if (lastSubmission) {
    await createSaga(lastSubmission);
  } else {
    window.location.reload();
  }
});

chaosForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const body = {
    mode: document.querySelector("#chaosMode").value,
    delayMs: Number(document.querySelector("#chaosDelay").value),
    settlementPendingChecks: Number(document.querySelector("#pendingChecks").value)
  };
  try {
    const profile = await fetchJson(`/api/v1/chaos/providers/${provider.value}`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body)
    });
    renderChaosProfile(profile);
    document.querySelector("#chaosMessage").textContent = `${selectedProviderLabel()} is now ${humanize(profile.mode)}.`;
  } catch (error) {
    document.querySelector("#chaosMessage").textContent = error.message;
  }
});

resetChaosButton.addEventListener("click", async () => {
  try {
    const profile = await fetchJson(`/api/v1/chaos/providers/${provider.value}`, { method: "DELETE" });
    renderChaosProfile(profile);
    document.querySelector("#chaosMessage").textContent = `${selectedProviderLabel()} was restored to normal processing.`;
  } catch (error) {
    document.querySelector("#chaosMessage").textContent = error.message;
  }
});

refreshDeadLetters.addEventListener("click", loadDeadLetters);

async function createSaga(submission) {
  setBusy(true);
  hideStates();
  try {
    const response = await fetch("/api/v1/sagas", {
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
    currentSagaId = body.id;
    renderSaga(body, `${response.status} ${response.statusText}`);
    replayExplanation.hidden = !body.idempotencyReplayed;
    await pollSaga(body.id);
  } catch (error) {
    renderError(error);
  } finally {
    setBusy(false);
  }
}

async function pollSaga(sagaId) {
  if (polling) {
    return;
  }
  polling = true;
  try {
    for (let attempt = 0; attempt < 20; attempt += 1) {
      const saga = await fetchJson(`/api/v1/sagas/${sagaId}`, { cache: "no-store" });
      renderSaga(saga, "Live event stream");
      if (terminalStatuses.has(saga.status)) {
        await loadDeadLetters();
        return;
      }
      await delay(800);
    }
  } catch (error) {
    renderError(error);
  } finally {
    polling = false;
  }
}

async function loadSaga(sagaId) {
  try {
    const saga = await fetchJson(`/api/v1/sagas/${sagaId}`, { cache: "no-store" });
    renderSaga(saga, "Refreshed");
  } catch (error) {
    renderError(error);
  }
}

function renderSaga(saga, requestState) {
  emptyState.hidden = true;
  errorState.hidden = true;
  resultState.hidden = false;
  receiptStatus.hidden = false;
  const statusBadge = document.querySelector("#statusBadge");
  statusBadge.textContent = saga.status;
  statusBadge.dataset.status = saga.status;
  document.querySelector("#httpStatus").textContent = requestState;
  document.querySelector("#resultId").textContent = saga.id;
  document.querySelector("#resultProvider").textContent = providerLabels.get(saga.provider) || saga.provider;
  document.querySelector("#resultReference").textContent = saga.providerReference || "waiting";
  document.querySelector("#resultVersion").textContent = saga.version;
  document.querySelector("#resultChecks").textContent = saga.settlementChecks;
  document.querySelector("#resultFailure").textContent = saga.failureReason || "none";
  renderTimeline(saga.events || []);
}

function renderTimeline(events) {
  const timeline = document.querySelector("#timeline");
  const items = events.map((event) => {
    const item = document.createElement("li");
    const sequence = document.createElement("span");
    const content = document.createElement("div");
    const title = document.createElement("strong");
    const time = document.createElement("small");
    sequence.textContent = String(event.sequenceNumber);
    title.textContent = humanize(event.type);
    time.textContent = new Date(event.occurredAt).toLocaleTimeString();
    content.append(title, time);
    item.append(sequence, content);
    return item;
  });
  timeline.replaceChildren(...items);
}

async function loadChaosProfile() {
  try {
    const profiles = await fetchJson("/api/v1/chaos/providers", { cache: "no-store" });
    const profile = profiles.find((candidate) => candidate.provider === provider.value);
    if (profile) {
      renderChaosProfile(profile);
    }
  } catch (error) {
    document.querySelector("#chaosMessage").textContent = error.message;
  }
}

function renderChaosProfile(profile) {
  document.querySelector("#chaosMode").value = profile.mode;
  document.querySelector("#chaosDelay").value = profile.delayMs;
  document.querySelector("#pendingChecks").value = profile.settlementPendingChecks;
  const circuitBadge = document.querySelector("#circuitBadge");
  circuitBadge.textContent = profile.circuitState;
  circuitBadge.dataset.state = profile.circuitState;
}

async function loadDeadLetters() {
  const empty = document.querySelector("#deadLetterEmpty");
  const list = document.querySelector("#deadLetterList");
  try {
    const records = await fetchJson("/api/v1/dead-letters?limit=20", { cache: "no-store" });
    empty.hidden = records.length > 0;
    const items = records.map((record) => deadLetterItem(record));
    list.replaceChildren(...items);
  } catch (error) {
    empty.hidden = false;
    empty.textContent = error.message;
    list.replaceChildren();
  }
}

function deadLetterItem(record) {
  const item = document.createElement("li");
  const content = document.createElement("div");
  const title = document.createElement("strong");
  const reason = document.createElement("small");
  title.textContent = `${humanize(record.category)} - ${record.status}`;
  reason.textContent = record.reason;
  content.append(title, reason);
  item.append(content);
  if (record.status === "OPEN") {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "secondary-button";
    button.textContent = "Replay";
    button.addEventListener("click", async () => {
      button.disabled = true;
      try {
        await fetchJson(`/api/v1/dead-letters/${record.id}/replay`, { method: "POST" });
        await loadDeadLetters();
      } catch (error) {
        button.disabled = false;
        document.querySelector("#deadLetterEmpty").textContent = error.message;
      }
    });
    item.append(button);
  }
  return item;
}

function renderError(error) {
  emptyState.hidden = true;
  resultState.hidden = true;
  errorState.hidden = false;
  receiptStatus.hidden = true;
  document.querySelector("#errorTitle").textContent = error.title || "Could not reach Settlivo";
  document.querySelector("#errorDetail").textContent = error.message || "Retry shortly.";
}

function hideStates() {
  emptyState.hidden = true;
  resultState.hidden = true;
  errorState.hidden = true;
  receiptStatus.hidden = true;
  replayExplanation.hidden = true;
}

function setBusy(busy) {
  submitButton.disabled = busy;
  replayButton.disabled = busy;
  refreshButton.disabled = busy;
}

async function fetchJson(url, options = {}) {
  const response = await fetch(url, options);
  const body = await response.json().catch(() => ({}));
  if (!response.ok) {
    throw new ApiError(body.title || "Request failed", body.detail || `HTTP ${response.status}`);
  }
  return body;
}

function humanize(value) {
  return value.toLowerCase().replaceAll("_", " ").replace(/\b\w/g, (character) => character.toUpperCase());
}

function selectedProviderLabel() {
  return provider.options[provider.selectedIndex].text;
}

function renderDestinationOptions() {
  const options = (providerDestinations.get(provider.value) || []).map(([value, label]) => {
    const option = document.createElement("option");
    option.value = value;
    option.textContent = label;
    return option;
  });
  destinationToken.replaceChildren(...options);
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

renderDestinationOptions();
Promise.all([loadChaosProfile(), loadDeadLetters()]);
