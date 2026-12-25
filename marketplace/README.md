# Legacy Marketplace migration input

This directory is frozen. It is not an active Commerce capability and must not receive new Marketplace behavior.

The canonical repository is [andalus-ai/numou-marketplace](https://github.com/andalus-ai/numou-marketplace).

The source in this directory is retained temporarily as migration input. Its seller-scoped order lifecycle, idempotent order creation, durable checkout saga, PostgreSQL adapters, migrations, and tests must be reconciled into the canonical repository before this directory is removed.

Do not add this module to the Commerce reactor. Do not duplicate listing, storefront, discovery, cart, order, or checkout behavior here. Commerce integrations must use public Marketplace contracts.

See the canonical repository's `docs/consolidation/legacy-commerce-marketplace.md` for the inventory, target mapping, verification gates, and removal criteria.
