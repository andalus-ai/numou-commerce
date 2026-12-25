ALTER TABLE pos_checkout_session
    ADD COLUMN recovery_claim_token UUID,
    ADD COLUMN recovery_claim_until TIMESTAMPTZ;

DROP INDEX IF EXISTS ix_pos_checkout_reconciliation;

CREATE INDEX ix_pos_checkout_reconciliation
    ON pos_checkout_session (tenant_id, status, updated_at, recovery_claim_until)
    WHERE status IN ('PAYMENT_PENDING', 'PAYMENT_UNKNOWN', 'PAID', 'COMPENSATION_REQUIRED');
