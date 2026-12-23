# Numou Commerce — Agent Guidance

This repository contains reusable commerce capabilities. Read `docs/capability-catalog.md` before changing module ownership, dependencies, or public contracts.

## Non-negotiable boundaries

- Keep capabilities independently composable; channel applications must depend inward on capability APIs, never the reverse.
- Reuse existing Numou capabilities before adding overlapping models or services.
- Keep domain rules in domain modules, use-case orchestration in application modules, ports in SPI/port packages, and technology integrations in adapters.
- Tenant and actor identity must come from trusted host context. Never trust caller-supplied tenant IDs as authorization.
- Scope every persistence lookup and mutation by tenant. Enforce uniqueness and concurrency invariants in the database where races are possible.
- Use idempotency for externally retried commands and transactional outbox/inbox patterns for durable integration. Never publish external events inside a database transaction.
- Do not duplicate Party/Identity, Document, Inventory, Payment, Finance, or Workflow ownership.
- Keep Marketplace and Crowdsource implementation in their dedicated repositories. The legacy `marketplace/` tree is migration residue and is not part of the root reactor; do not extend or delete it until migration parity is explicitly verified.
- Avoid god classes, duplicated module READMEs, and thin wrappers around existing APIs.

## Change workflow

1. Inspect the capability catalog and existing code before creating a module.
2. Preserve public contracts or document a deliberate versioned change.
3. Add domain and application tests for invariants, tenant isolation, replay, and failure paths.
4. Add adapter integration tests for database constraints, locking, migrations, and transaction boundaries.
5. Update the capability catalog when ownership or dependencies change.
6. Run the narrow module tests, then the Commerce reactor build from the Numou workspace. Record any environment limitation; never claim unrun validation.

## Build context

The Commerce root POM inherits `numou-framework` from the parent Numou workspace via `../core/framework/pom.xml`. This repository is currently a workspace module, not a standalone Maven checkout.
