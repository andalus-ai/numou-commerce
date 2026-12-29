# Numou Commerce Pricing

Pricing owns commercial price resolution and immutable quote snapshots used by checkout. It is distinct from Finance billing/invoice-time calculations.

## Modules

- `numou-pricing-domain`: pricing context/results and immutable checkout quote snapshot.
- `numou-pricing-spi`: price source ports and tenant-scoped checkout quote/resolution/authorization/repository ports.
- `numou-pricing-application`: price resolution handlers and `CheckoutPriceQuoteApplicationService`.
- `numou-pricing-adapter`: existing in-memory price-book and option-price adapters for development/tests.
- `numou-pricing-postgres-adapter`: PostgreSQL quote snapshot/idempotency persistence with Flyway migration.

## Checkout quote

See [Checkout quote contract](docs/CHECKOUT-QUOTE-CONTRACT.md) for ownership, idempotency, persistence, and host integration requirements.

The quote application service requires a tenant-scoped `CheckoutPriceResolutionPort` and an authorization adapter. `numou-pricing-postgres-adapter` implements the durable quote repository with one transaction for the idempotency claim, immutable header, and all line snapshots. PostgreSQL Testcontainers coverage exercises replay, tenant-scoped keys, changed-payload conflicts, concurrent claims, and rollback. A production tenant-aware price-resolution and authorization composition is still host-supplied and must be wired before enabling checkout quotes.

## Compatibility

The existing single-offering `ResolvePriceQuery` API remains unchanged. Checkout quote resolution is additive and does not require current price-resolution consumers to migrate.
