# Security policy

## Supported version

The latest commit on `main` is the only supported portfolio version.

## Reporting

Do not open a public issue containing credentials, personal data, or an exploit. Use
GitHub's private vulnerability reporting feature when enabled for this repository.

## Security boundaries

- Settlivo is synthetic-only and rejects destination values without the `demo_` prefix.
- Public mode has bounded per-instance write rates but is not a substitute for gateway
  authentication, distributed rate limiting, fraud controls, or customer authorization.
- API-key mode compares keys in constant time and requires at least 32 characters. It is a
  deployment option, not a full identity or authorization model.
- Secrets are environment-only. `.env`, build outputs, logs, and IDE metadata are ignored.
- Error responses expose a correlation ID and safe validation detail, never stack traces.
- Browser assets are same-origin and protected by CSP, frame denial, no-referrer, and
  restricted browser-feature headers.
- Database constraints repeat critical API invariants so alternate writers cannot bypass
  them silently.

## Production work still required

Before handling real value, add authenticated principals, account-level authorization,
immutable audit retention, encrypted sensitive fields, key rotation, distributed gateway
limits, reconciliation, ledger posting, sanctions/fraud controls, backup restore drills,
broker authentication, consumer deduplication, and a reviewed incident-response process.
