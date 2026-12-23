# Numou Crowdsourcing

Crowdsourcing is a reusable capability for campaigns that invite participants to complete
bounded tasks and submit evidence for review. It is deliberately separate from marketplace
catalog/order lifecycles, while remaining composable with Commerce channels.

## Ownership boundaries

- **Crowdsourcing** owns campaigns, task definitions, participation/assignment (next slice),
  submissions, review decisions, disputes (later slice), and reward eligibility references.
- **Party / Identity** owns participant and campaign-owner identities. Persist Party IDs, not
  duplicate user profiles.
- **Document / Media** owns uploaded evidence and attachments. Store document identifiers,
  not binary payloads.
- **Finance** owns reward money, escrow/holds, payables, settlement, payout, refunds, and
  reconciliation. Crowdsourcing emits an approved reward obligation/reference; it does not
  implement a wallet or payment ledger.
- **Project / Workforce** may provide task execution or skills context through ports; neither
  becomes a mandatory dependency of the core domain.
- **Gamelan** may orchestrate long-running workflows, but domain invariants remain synchronous
  and testable in this module.

## Initial domain model

- CrowdCampaign: tenant-owned campaign lifecycle.
- CrowdTask: bounded task definition, time window, capacity, and reward-policy reference.
- CrowdSubmission: participant response with Document references and explicit review state.

All aggregates carry tenantId; application adapters must derive tenant scope from trusted
request context and must never trust a caller-supplied tenant ID as authorization. Cross-tenant
lookups must behave as not-found. IDs for Party, Document, and reward policies are references,
not local copies of those aggregates.

## Next implementation slices

1. Application ports and use cases for campaign publication, task participation, submission,
   review, and idempotent reward-eligibility events.
2. Durable PostgreSQL persistence, migrations, tenant-scoped uniqueness/foreign-key strategy,
   optimistic concurrency, and transactional outbox.
3. Marketplace listing/seller onboarding/discovery and order integration audit, preserving
   existing Commerce, Inventory, Fulfillment, and Finance ownership.
4. Integration tests for tenant isolation, capacity races, duplicate requests, review replay,
   and reward handoff failure recovery.
