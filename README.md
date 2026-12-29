# Numou Commerce

Reusable, independently composable commerce capabilities for Numou products.

Start with [the capability catalog](docs/capability-catalog.md) for module ownership, boundaries, and composition guidance. Repository-wide implementation rules are in [AGENTS.md](AGENTS.md).

## Active capabilities

Offering · Configuration · Pricing · Promotion · Affiliate · POS · Kiosk · Omnichannel

Pricing's tenant-scoped checkout quote contract and durability requirements are documented in [pricing/README.md](pricing/README.md).

Marketplace and Crowdsource are maintained in their dedicated repositories:

- https://github.com/andalus-ai/numou-marketplace
- https://github.com/andalus-ai/numou-crowdsource

The legacy `marketplace/` directory is excluded from the root reactor and is retained temporarily for migration-parity review. Do not extend it.

## Build

This module currently inherits the Numou workspace parent from `../core/framework/pom.xml`; build it from the Numou workspace root rather than as an isolated checkout.

```bash
mvn -pl commerce -am test
```

Adjust the `-pl` path to the actual workspace checkout directory if it differs.
