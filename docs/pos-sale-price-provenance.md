# POS sale price provenance

## Purpose

A POS sale line records the commercial unit price accepted for that sale.
Pricing and Promotion remain responsible for calculating it. POS stores neutral
evidence to explain the accepted value later, without depending on either
capability's domain model or re-running its rules.

## Snapshot

`SaleLine.priceProvenance` is optional for backward compatibility. When
present, it contains:

- `priceListReference`: optional opaque reference to the price list used.
- `baseUnitPrice`: the unit price before captured adjustments.
- `adjustments`: ordered unit-price adjustments. Each has a kind
  (`PRICE_ADJUSTMENT` or `PROMOTION`), opaque source reference, and signed
  monetary amount.

The invariant is:

```
baseUnitPrice + sum(adjustments.amount) = SaleLine.unitPrice
```

All values use the same currency and the calculated price cannot be negative.
Adjustment order is preserved as part of the accepted explanation.

Adjustment amounts are normalized to the unit-price basis before they enter
this snapshot. An upstream promotion result that reports a line/cart-level
adjustment must be allocated by its owning integration according to its
declared allocation and rounding rules; POS must not invent that allocation.

## Ownership and integration

- Pricing owns price-list resolution and pricing adjustment semantics.
- Promotion owns eligibility, stacking, and benefit calculation.
- POS owns the accepted sale-line snapshot and verifies provenance reconciles
  to the accepted unit price.
- Source references are opaque. POS does not query source aggregates or retain
  their persistence models.
- Tax is intentionally excluded. A future tax integration must define
  authoritative tax components, inclusive/exclusive treatment, line versus
  document allocation, rounding, and jurisdiction evidence before POS stores
  tax snapshots.

## Compatibility and idempotency

The new provenance field is nullable. Existing/manual lines and persisted JSON
without the field remain valid; callers using the prior seven- or
eight-argument constructors remain source-compatible. Integrations should
populate provenance whenever authoritative source data is available.

Sale-line command idempotency fingerprints include the price-list reference,
base unit price, and every ordered adjustment's kind, source reference, amount,
and currency. Reusing an idempotency key with changed price provenance is
therefore a semantic conflict rather than an accepted replay.
