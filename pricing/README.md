# Numou Commerce Pricing

Pricing owns commercial price resolution and immutable quote snapshots used by checkout. It is distinct from Finance billing/invoice-time calculations.

## Modules

- `numou-pricing-domain`: pricing context/results and immutable checkout quote snapshot.
- `numou-pricing-spi`: price source ports and tenant-scoped checkout quote/resolution/authorization/repository ports.
- `numou-pricing-application`: price resolution handlers and `CheckoutPriceQuoteApplicationService`.
- `numou-pricing-adapter`: existing in-memory price-book and option-price adapters for development/tests.

## Checkout quote

See [Checkout quote contract](docs/CHECKOUT-QUOTE-CONTRACT.md) for ownership, idempotency, persistence, and host integration requirements.

The new quote service is contract-first: a production host must supply a tenant-scoped `CheckoutPriceResolutionPort`, an authorization adapter, and a durable `CheckoutPriceQuoteRepository`. The current in-memory adapter module is not a production quote store. Do not claim durable checkout quote support until a database adapter proves atomic idempotency/snapshot persistence, tenant isolation, concurrency, rollback, and recovery.

## Compatibility

The existing single-offering `ResolvePriceQuery` API remains unchanged. Checkout quote resolution is additive and does not require current price-resolution consumers to migrate.
