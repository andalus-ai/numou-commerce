# Numou Marketplace

The marketplace capability owns seller listings, marketplace discovery metadata, and
buyer/seller order coordination. It composes existing Commerce Offering, Pricing,
Inventory, Fulfillment, Party/Identity, and Finance capabilities instead of duplicating them.

## Ownership boundaries

- **Marketplace** owns listing lifecycle and marketplace-specific order coordination.
- **Offering / Product** owns canonical sellable product and service definitions.
- **Pricing** owns price books, price calculation, discounts, and price validity.
- **Inventory** owns availability, reservations, release, and commit. A listing is not stock.
- **Party / Identity** owns seller identity, legal/KYC attributes, and tenant membership.
- **Fulfillment / Courier** owns fulfillment and delivery execution.
- **Finance** owns seller payables, marketplace fees, settlement, payout, reserves/holds,
  refunds/chargebacks, and reconciliation. Marketplace records references and policy inputs;
  it does not create a parallel wallet or ledger.

A marketplace order remains seller-scoped. Multi-seller carts must be decomposed into seller
orders by an application-level checkout orchestration boundary; do not weaken the existing
single-seller order invariant.

## Initial listing foundation

MarketplaceListing references canonical offering and price-book identifiers and owns
descriptive content plus DRAFT/PUBLISHED/PAUSED/ARCHIVED visibility transitions. It does
not duplicate product attributes, calculate price, or claim inventory.

## Outstanding hardening

The existing order foundation must be audited end-to-end before production use. In particular,
verify durable reservation/release/commit semantics, idempotency, optimistic concurrency,
transactional outbox delivery, and failure recovery across Inventory, Payment, and Fulfillment.
