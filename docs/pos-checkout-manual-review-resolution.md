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


## HTTP operator API

The adapter exposes:

`POST /api/v1/pos/checkouts/{checkoutId}/manual-review/resolutions`

Required headers:

- `Authorization`: authenticated by the host's configured Quarkus security mechanism.
- `X-Tenant-ID`: tenant selector; it is not trusted until matched against the validated identity attribute.
- `Idempotency-Key`: tenant-scoped command key (maximum 160 characters).

JSON body:

```json
{
  "expectedCheckoutVersion": 12,
  "reason": "Payment provider confirms capture; inventory reservation expired",
  "decision": "REQUEST_CROSS_CAPABILITY_RECONCILIATION"
}
```

The endpoint does not accept tenant or actor identifiers in the JSON body. It returns the durable resolution receipt. Replays return the original receipt with `replayed=true`.

### Host security mapping

The `QuarkusCheckoutManualReviewAuthorizationAdapter` requires all of the following:

- a non-anonymous `SecurityIdentity`;
- role `POS_CHECKOUT_MANUAL_REVIEW_RESOLVE`;
- validated identity attribute `tenant_id` exactly matching `X-Tenant-ID`;
- a non-blank authenticated principal name, recorded as the actor.

The host must map the tenant claim from its verified authentication token into the `tenant_id` identity attribute and grant the role only through its trusted authorization policy. Do not populate this attribute from an untrusted request header. If the claim or role is missing, the operation fails closed.

The POS adapter deliberately does not choose an OIDC provider, issuer, token format, or tenant-claim mapping; those belong to the deploying host's identity configuration.
