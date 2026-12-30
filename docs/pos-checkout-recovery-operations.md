# POS checkout recovery operations

## Recovery outcomes

A tenant-scoped recovery pass claims a bounded batch and reconciles each checkout using the persisted payment and Inventory references. The report separates terminal completion, cancellation, unresolved/pending work, manual-review escalation, and processing errors.

| Outcome | Meaning | Automated behavior |
| --- | --- | --- |
| completed | Payment and Inventory finalization are reconciled | No further recovery |
| cancelled | Payment is terminally unsuccessful and active reservation is released or already unavailable | No further recovery |
| pending | External state remains unresolved, or a reservation is at risk while payment is unresolved | Retry according to recovery policy |
| manual review required | Payment and reservation have contradictory or unsafe terminal outcomes | Excluded from automated claims; operator resolution required |
| error | Reconciliation threw an exception during this pass | Claim released; eligible for a later retry unless state changed |

Manual-review checkouts are not part of the automatic recovery claim query. The separate tenant-scoped manual-review queue is the operator worklist. A manual-review outcome produced during a recovery pass is counted separately from pending work.

## Metrics

Micrometer exports low-cardinality counters:

- `numou.pos.checkout.recovery.passes{outcome=success|with_errors}`
- `numou.pos.checkout.recovery.checkouts{outcome=attempted|completed|cancelled|pending|manual_review_required|error}`
- `numou.pos.checkout.recovery.duration`

Tenant IDs, checkout IDs, payment IDs, reservation references, and exception messages are not metric tags. Detailed identifiers belong in access-controlled structured logs or the tenant-scoped operator queue, not metric dimensions.

## Safety rules

- Recovery is tenant-scoped and bounded (1–500 candidates per pass).
- A lease coordinates competing workers; stable capability idempotency and optimistic checkout versions remain the correctness boundary.
- Manual-review cases are never auto-retried, re-reserved, re-charged, or refunded by POS.
- Telemetry failures must not change checkout business outcomes.
