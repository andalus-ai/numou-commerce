# POS checkout manual-review resolution

## Purpose

`MANUAL_REVIEW_REQUIRED` is a safety stop, not an ordinary retry state. It means payment and reservation observations cannot be reconciled safely by the automated checkout saga. An operator decision must not silently convert that uncertainty into a charge, refund, stock commit, or stock release.

The POS manual-review resolution use case records an operator's decision and emits a durable integration event. It does **not** mutate the checkout session, call Payment, call Inventory, or declare either external capability's state authoritative.

## Command contract

A resolution command contains:

- tenant ID and checkout ID;
- expected checkout version observed by the operator;
- tenant-scoped idempotency key;
- non-empty reason;
- one explicit decision.

The authenticated actor is obtained from the host authorization adapter. It is not accepted from request input. The adapter must enforce the tenant-scoped `POS_CHECKOUT_MANUAL_REVIEW_RESOLVE` permission and return the authenticated actor identifier.

Supported decisions:

- `REQUEST_FINANCE_RECONCILIATION`
- `REQUEST_INVENTORY_RECONCILIATION`
- `REQUEST_CROSS_CAPABILITY_RECONCILIATION`
- `ESCALATE_WITHOUT_AUTOMATED_ACTION`

These are routing/intent decisions, not instructions to directly mutate another capability. A host workflow or capability integration must independently validate the current authoritative state and perform any permitted Finance or Inventory operation with its own idempotency and authorization controls.

## Persistence and delivery guarantees

The PostgreSQL adapter:

1. serializes requests sharing a tenant-scoped idempotency key;
2. returns the original receipt for a semantically identical replay;
3. rejects reuse of that key with different checkout, version, actor, reason, or decision;
4. locks and verifies the checkout is still `MANUAL_REVIEW_REQUIRED` at the expected version;
5. appends an immutable resolution record;
6. inserts `PosCheckoutManualReviewResolutionRequested` into the POS transactional outbox in the same database transaction.

A stale checkout version fails closed. The resolution table is append-only by application contract; operational correction should be a new resolution with a new idempotency key, not an update or deletion.

## Operational boundary

- A recorded resolution does not clear `MANUAL_REVIEW_REQUIRED`.
- Do not automatically retry checkout, create a second payment, refund, reserve stock again, commit stock, or release stock solely because this event was recorded.
- Event consumers must be tenant-aware, idempotent, and re-check authoritative Payment/Inventory state before taking action.
- Finance remains authoritative for financial posting/refund outcomes; Inventory remains authoritative for reservation and stock movement outcomes.
- A later, separately designed reconciliation-completion workflow may record verified outcomes and transition the POS checkout. This initial command intentionally does not do that.

## Integration status

This change adds the application contract and PostgreSQL persistence/outbox adapter. It does not bind a concrete host authorization provider, expose a REST endpoint, or implement a Finance/Inventory event consumer. Those are explicit host integration tasks; the authorization port must be bound before exposing the command to operators.
