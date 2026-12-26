# Commerce Capability Catalog

This catalog is the ownership index for `numou-commerce`. The root Maven reactor currently includes the eight active capabilities below. Each capability is an optional module family; host products select only the capabilities they need.

## Active capabilities

| Capability | Owns | Must not own |
| --- | --- | --- |
| Offering | Commercial availability of a product/service offering, channel eligibility, validity, activation and retirement | Product master identity, inventory balances, price calculation, marketplace seller discovery |
| Configuration | Transaction-scoped customer selections and validation against product specifications | Durable product specification master, product catalog, pricing rules |
| Pricing | Commerce price lists, entries, context-aware price resolution and price result contracts | Finance billing/accounting price calculations, invoice posting, payment settlement |
| Promotion | Promotion definitions/rules, eligibility evaluation, benefit composition and stacking policies | Price-list ownership, payment capture, finance ledger, inventory reservation |
| Affiliate | Partner programs, membership, referrals, attribution, commissions, settlement instructions and durable affiliate integration events | Party identity, finance ledger truth, payment rails, generic workflow engine |
| POS | Register/shift and sale lifecycle, accepted sale-line price snapshots and optional price provenance, sale command idempotency, POS checkout orchestration, POS outbox/inbox and operational replay | Payment provider internals, inventory master/stock ownership, accounting ledger |
| Kiosk | Kiosk device/session lifecycle and self-service interaction orchestration | POS sale invariants, payment provider internals, product/offering master |
| Omnichannel | Optional channel coordination, channel state synchronization and payload delivery | Reimplementation of Offering, Pricing, Promotion, POS, Marketplace, or fulfillment domain rules |

## Composition and ownership rules

- **Offering → Configuration → Pricing → Promotion** is a natural evaluation flow, not a mandatory runtime dependency chain. Keep contracts ID-based and avoid importing another capability's persistence model.
- POS and Kiosk are channel applications. They may compose Offering, Configuration, Pricing, Promotion, Payment, Inventory, and Fulfillment through application ports/contracts; they do not become the owner of those capabilities.
- Omnichannel coordinates channels and delivery. It must remain optional and must not become a shared dependency required by every domain module.
- Affiliate owns attribution and commission business rules. Finance remains authoritative for money, ledger postings, payables, settlement execution and payouts; Affiliate integrates through versioned Finance ports/events.
- Marketplace is developed in `andalus-ai/numou-marketplace`; Crowdsource is developed in `andalus-ai/numou-crowdsource`. Do not reintroduce either as an active child module here.
- Identity/Party, Document, Inventory, Payment, Finance and Workflow are external Numou capabilities. Reference their stable IDs/contracts; do not copy their aggregates or tables.

## POS sale price provenance

POS sale lines retain the accepted unit price and may preserve a neutral
provenance snapshot: an optional opaque price-list reference, base unit price,
and ordered unit-price adjustments. Each adjustment records whether it came
from a Pricing adjustment or Promotion and carries the source capability's
opaque reference. The breakdown must reconcile to the accepted
`SaleLine.unitPrice` in the same currency.

This is evidence, not executable pricing policy. POS does not resolve price
lists, re-evaluate promotions, or import Pricing/Promotion domain types.
Legacy/manual lines may omit provenance, and a price-list reference may be
absent when the accepted price did not come from a price list. Tax breakdowns
are deliberately not modeled until an authoritative tax contract defines
allocation and rounding semantics.

See [POS sale price provenance](pos-sale-price-provenance.md) for details.

## POS checkout integration contract

POS checkout composes the external Inventory and Payment capabilities through ports; it does not own their operation state. Read [`pos-checkout-capability-contract.md`](pos-checkout-capability-contract.md) before implementing or changing a checkout capability adapter. The contract defines stable operation keys, request-fingerprint conflict behavior, ambiguous-timeout recovery, and required conformance tests. The Payment API already exposes tenant-scoped idempotency and semantic-conflict behavior; Inventory host adapters must satisfy the documented requirements before production use.

## Module structure

Where applicable, keep the dependency direction:

```text
domain
  ↑
application ← SPI / ports
  ↑
adapters (database, messaging, HTTP, scheduler, provider integrations)
```

Adapters implement application-facing ports. Domain modules remain framework- and transport-independent. Application modules orchestrate use cases and must not depend on concrete persistence or provider adapters.

## Migration residue

The root `pom.xml` excludes the legacy `marketplace/` directory. That tree contains older order and checkout implementation and is intentionally not an active Commerce capability. It must not receive new feature work. Do not delete it until the dedicated Marketplace repository has explicitly absorbed and verified the required behavior, migrations, and tests.

## Current reactor modules

The root aggregator includes:

- `offering`
- `configuration`
- `pricing`
- `promotion`
- `affiliate`
- `pos`
- `kiosk`
- `omnichannel`

The `bom/` directory is aligned with the wider Numou workspace and is not currently a child module of this Commerce aggregator.
