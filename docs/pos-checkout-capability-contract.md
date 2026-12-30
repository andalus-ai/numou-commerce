# POS checkout external capability contract

POS checkout is a retryable saga. Commerce owns checkout orchestration and its
local state; Inventory owns reservations and stock finalization; Payment owns
payment obligations, provider execution, and payment reconciliation. A checkout
timeout is never evidence that an external operation failed.

## Operation identity

Every external command must use the stable key derived from the checkout ID:

| Operation | Idempotency key |
| --- | --- |
| Reserve inventory | `pos:<checkoutId>:reserve` |
| Create payment obligation | `pos:<checkoutId>:payment` |
| Commit reservation | `pos:<checkoutId>:commit-stock` |
| Release reservation | `pos:<checkoutId>:release-stock` |

Keys are scoped by tenant and operation at the capability boundary. A capability
must durably persist the first accepted request and its semantic fingerprint.
A replay with the same key and same fingerprint returns the original operation;
the same key with a different fingerprint must fail with an explicit conflict.
Do not silently return an unrelated operation.

Fingerprints must be computed from canonical semantic fields, not mutable
presentation text or map iteration order. Include tenant and operation identity.
For payment creation include checkout reference, amount, and currency. For
inventory reservation include checkout/sale reference and the canonical item,
quantity, and location requirements. Commit/release fingerprints include the
reservation reference and operation kind. Hashes are useful for storage and
comparison, but must not replace authorization or tenant scoping.

## POS accepted-price snapshot

The POS sale is the accepted commercial snapshot at the point its lines are
recorded. Each `SaleLine` retains quantity, unit of measure, unit price,
currency (through `Money`), item/display references, and an optional opaque
Offering reference. POS does not own the underlying product, price-list, tax,
or promotion rules.

The `CheckoutPricingPort` receives the persisted sale and must calculate the
payable amount against those exact line snapshots. It must not silently refresh
unit prices from the current catalog or price list during checkout. If a
business flow needs repricing, it must do so explicitly before checkout through
the versioned sale command path, with the resulting accepted values persisted
on the sale. Pricing and Promotion remain authoritative for their respective
evaluation policies; POS only preserves the accepted sale and checkout amount.

The first checkout creation persists the returned amount in
`CheckoutSession.amount`. A retry for the same tenant + checkout ID + sale ID
must reuse that amount and must not call pricing again, even if catalog prices,
promotion availability, or the sale read model subsequently change. Payment
creation and reconciliation must continue to match this persisted amount and
currency. This makes the checkout amount stable across retries; it does not
claim that POS currently persists a detailed tax or promotion allocation
breakdown on each sale line.

## Payment capability

The shared `PaymentApplicationPort` contract in Numou Finance already requires
durable tenant-scoped idempotency, returns an existing obligation only for an
identical request, and defines `IdempotencyConflictException` for semantic
request reuse. It also explicitly prohibits interpreting timeouts as provider
failure.

The POS adapter passes the stable key and checkout reference through unchanged.
It additionally verifies that the returned obligation matches the requested
tenant, checkout reference, amount, and currency before exposing it to the
checkout saga. Idempotency conflicts are not converted into successful replays.

The checkout reconciler must continue to query the persisted payment ID and
must not release inventory while payment status is pending or unknown.

## Inventory capability requirements

Commerce now contains the POS application port and a transport-neutral
`InventoryCapabilityCheckoutAdapter` that delegates to a host-provided
`InventoryCheckoutClient`. It does not contain or bind a production transport
client, and it does not implement Inventory stock or reservation state. The
host client must provide the following behavior before production checkout:

- `reserve` is idempotent by tenant + operation + key + canonical request
  fingerprint and returns the same reservation reference on an identical replay.
- The demand resolver is checkout-scoped and must read an immutable checkout
  demand snapshot. An ambiguous retry must not rebuild demand from a mutable
  live sale/cart.
- Reusing a key for different sale, item, quantity, unit, or stock location
  returns an explicit idempotency conflict.
- Inventory reservation is one atomic sale-level operation: reserve all lines
  or none. Sequential per-line calls are not an acceptable substitute.
- `inspect` is tenant-authorized and returns Inventory's durable reservation
  state; POS must not calculate reservation expiry.
- `commit` and `release` are independently idempotent and mutually
  consistent; a reservation cannot be committed after it has been released
  or released after it has been committed without an explicit domain outcome.
- A timeout or transport error is treated as ambiguous. The same operation is
  retried with the same key/fingerprint or queried by its durable operation
  reference; a new key must not be generated to escape uncertainty.
- Reservation and operation lookups are tenant-authorized. A reservation ID
  alone is never treated as authorization.
- The capability returns durable references and normalized outcomes only;
  Commerce must not persist Inventory's stock ledger or provider internals.

The current Supply Chain Inventory API exposes single-item reservation
operations and does not yet provide the required atomic sale-level batch
contract. No production client should be bound until that Inventory capability
exists and passes its own atomicity/idempotency conformance tests.

## Recovery and persistence rules

- Persist the returned reservation reference and payment ID before advancing
  the checkout state.
- If a response is lost after the capability commits, retry the same operation
  and recover the original reference.
- If payment succeeds but inventory commit is unavailable, keep the checkout
  in `COMPENSATION_REQUIRED` and retry commit with the original key.
- If payment is pending or unknown, do not release the reservation.
- Reconcile payment against Inventory's tenant-authorized reservation status. If payment is pending/unknown and the reservation has expired or been released, mark the checkout `RESERVATION_AT_RISK` and continue polling payment without releasing or committing stock.
- If payment succeeds while the reservation is active, commit it with the original idempotency key. If Inventory reports it is already committed, complete locally without issuing stock again.
- If payment succeeds but Inventory reports the reservation expired/released, or payment fails after Inventory reports stock committed, move to `MANUAL_REVIEW_REQUIRED`; stop automatic retries and require an explicit operational/financial resolution.
- `MANUAL_REVIEW_REQUIRED` is deliberately excluded from automated recovery claims. POS does not invent a replacement reservation, auto-charge again, or issue a refund; Inventory and Finance remain authoritative for those actions.
- Keep all local reads and writes tenant-scoped. Never trust a caller-provided
  tenant ID as authorization; derive it from trusted host context.
- Recovery workers claim a bounded tenant-scoped batch with an expiring lease. PostgreSQL uses `FOR UPDATE SKIP LOCKED` so concurrent workers do not select the same unexpired claim; abandoned claims become eligible after expiry.
- A recovery lease is coordination, not a domain lock or proof of external completion. Keep stable capability idempotency keys and optimistic checkout version checks as the correctness boundary. Release claims after normal processing; process crashes rely on lease expiry.
- Do not add Inventory or Payment aggregates, provider state, or money-ledger
  state to Commerce.

## Required conformance tests

Each concrete capability adapter should test: identical replay returns the
same durable reference; key reuse with a changed fingerprint conflicts;
concurrent identical requests create one operation; timeout-after-commit can
be reconciled by replay/query; tenant isolation prevents cross-tenant lookup;
and terminal commit/release transitions cannot contradict one another.
