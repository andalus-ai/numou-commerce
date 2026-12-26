ALTER TABLE pos_checkout_session
    DROP CONSTRAINT pos_checkout_session_status_check;

ALTER TABLE pos_checkout_session
    ADD CONSTRAINT pos_checkout_session_status_check CHECK (status IN (
        'STOCK_PENDING', 'PAYMENT_PENDING', 'PAYMENT_UNKNOWN', 'PAID',
        'COMPLETED', 'COMPENSATION_REQUIRED', 'RESERVATION_AT_RISK',
        'MANUAL_REVIEW_REQUIRED', 'CANCELLED'
    ));

DROP INDEX IF EXISTS ix_pos_checkout_reconciliation;

CREATE INDEX ix_pos_checkout_reconciliation
    ON pos_checkout_session (tenant_id, status, updated_at, recovery_claim_until)
    WHERE status IN (
        'PAYMENT_PENDING', 'PAYMENT_UNKNOWN', 'PAID',
        'COMPENSATION_REQUIRED', 'RESERVATION_AT_RISK'
    );

CREATE INDEX ix_pos_checkout_manual_review
    ON pos_checkout_session (tenant_id, updated_at, checkout_id)
    WHERE status = 'MANUAL_REVIEW_REQUIRED';
