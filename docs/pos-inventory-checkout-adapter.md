# POS Inventory checkout adapter

## Ownership

POS owns checkout orchestration and local checkout state. Inventory owns item/warehouse stock, reservation state, stock movements, and atomic reserved-stock issue. Commerce must not implement a second inventory ledger or reservation aggregate.

## Adapter flow

1. InventoryCapabilityCheckoutAdapter receives tenant, checkout ID, sale ID, and the stable reservation idempotency key.
2. CheckoutInventoryDemandResolver resolves the persisted sale into Inventory item IDs, warehouse IDs, quantities, and UOMs. This host integration policy maps Commerce item references and branch/register fulfilment context to Inventory identities. It must not infer an Inventory item ID from a display SKU unless that mapping is authoritative.
3. InventoryCheckoutClient.reserve submits the complete sale demand as one sale-level reservation command.
4. The adapter validates that the returned durable reservation receipt belongs to the same tenant and checkout.
5. Commit and release forward the exact stable keys supplied by checkout orchestration.

## Required Inventory capability semantics

The client contract represents a sale-level reservation, not a loop of independent line reservations. The Inventory implementation must:
- validate every line and tenant before committing any reservation;
- reserve all lines atomically, or reserve none;
- persist a tenant-scoped idempotency receipt and semantic request fingerprint;
- return the same reservation aggregate reference for an identical replay;
- reject reuse of a key with changed sale/demand;
- commit by atomically issuing all reserved lines and transitioning the reservation aggregate to committed;
- release only active reservations and never reverse committed stock issues;
- return durable terminal outcomes for repeated commit/release calls;
- support recovery by retrying the same key after an ambiguous timeout.

The current single-item TenantScopedInventoryService API is not by itself sufficient to promise atomic multi-line sale reservation. A host client must not fake atomicity by making sequential per-line calls. The Inventory capability needs a sale-level/batch reservation contract before a production client can be bound.

## Integration constraints

- Tenant identity comes from authenticated request context, not an untrusted kiosk request body.
- The demand resolver must enforce branch/register-to-warehouse authorization.
- Use the checkout's stable keys: pos:<checkoutId>:reserve, pos:<checkoutId>:commit-stock, and pos:<checkoutId>:release-stock.
- Ambiguous transport failures are retried with the same key. Never generate a new key because a response was lost.
- Marketplace, Crowdsource, and POS do not own Inventory stock truth.
