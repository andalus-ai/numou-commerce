# Checkout price quote contract

## Ownership

Commerce Pricing owns price calculation and the immutable checkout quote snapshot. Marketplace owns the checkout attempt and seller-scoped orders. Inventory owns reservations. Pricing stores no stock, cart, order, payment, or settlement state.

## Application contract

`CheckoutPriceQuoteApplicationService` accepts a complete normalized multi-line request and:

1. Authorizes the tenant and buyer against every requested offering through `PricingCheckoutAuthorizationPort`.
2. Resolves each line through `CheckoutPriceResolutionPort`, whose contract is explicitly tenant-scoped. A global price-book fallback is not permitted.
3. Preserves listing, offering, seller, source-price-quote, product, description, quantity, unit, and per-unit amount in an immutable quote line.
4. Requires a completed configuration snapshot and consistent currency across the quote.
5. Persists the quote through `CheckoutPriceQuoteRepository.createOrGet` before returning it.

The quote has a stable UUID identity, tenant and buyer scope, cart reference, issue time, expiry, currency, and immutable line snapshots. The request fingerprint includes the commercial line identities, quantity/unit, buyer, price source, channel, customer reference, evaluation instant, configuration product/specification, and selected options.

## Idempotency and durability requirement

The repository contract is tenant-scoped. It must atomically persist the idempotency key, canonical fingerprint, and complete quote snapshot:

- Same tenant/key + same fingerprint returns the original quote and original expiry.
- Same tenant/key + different fingerprint fails with `CheckoutPriceQuoteIdempotencyConflictException`.
- A crash must never leave an idempotency claim without its quote snapshot, or a quote snapshot without its idempotency claim.
- Concurrent claims must produce one durable quote identity.
- Reads/replays must not recompute prices from mutable price lists.

The PostgreSQL adapter stores the idempotency claim, quote header, and all quote lines in one transaction. Its Testcontainers suite covers same-key replay, changed-fingerprint conflict, tenant-scoped keys, concurrent claims, and rollback of a partially written snapshot. The adapter's durable repository boundary is implemented; the host-supplied tenant-aware price resolver and authorization composition still require concrete integration and deployment validation.

## Host adapter responsibilities

The host maps the Marketplace checkout line and its validated configuration snapshot into `ResolveCheckoutPriceQuoteCommand.Line`. It must ensure the supplied `quantity` and `unit` describe the same normalized quantity passed in `PricingContext`; the host must not substitute unvalidated client configuration. It also supplies the authenticated tenant/buyer context to an authorization adapter.

`CheckoutPriceResolutionPort` is the tenant-scoped boundary to Pricing's existing resolution rules. Its implementation should reuse the Pricing price-book/option-adjustment algorithm while selecting data only inside the authorized tenant. Do not implement a second pricing engine in Marketplace.

## Deliberate exclusions

This contract does not reserve inventory, create seller orders, calculate tax unless the owning tax capability is explicitly composed, capture payment, settle funds, or calculate seller payouts. Those concerns remain with their respective owners.
