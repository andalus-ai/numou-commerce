CREATE TABLE IF NOT EXISTS pos_checkout_manual_review_resolution (
    resolution_id UUID PRIMARY KEY,
    tenant_id VARCHAR(80) NOT NULL,
    checkout_id UUID NOT NULL,
    checkout_version BIGINT NOT NULL CHECK (checkout_version >= 0),
    idempotency_key VARCHAR(160) NOT NULL,
    actor_id VARCHAR(200) NOT NULL CHECK (length(trim(actor_id)) > 0),
    reason VARCHAR(1000) NOT NULL CHECK (length(trim(reason)) > 0),
    decision VARCHAR(64) NOT NULL CHECK (decision IN (
        'REQUEST_FINANCE_RECONCILIATION',
        'REQUEST_INVENTORY_RECONCILIATION',
        'REQUEST_CROSS_CAPABILITY_RECONCILIATION',
        'ESCALATE_WITHOUT_AUTOMATED_ACTION'
    )),
    requested_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_pos_manual_review_resolution_idempotency UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT fk_pos_manual_review_resolution_checkout
        FOREIGN KEY (tenant_id, checkout_id)
        REFERENCES pos_checkout_session (tenant_id, checkout_id)
);

CREATE INDEX IF NOT EXISTS ix_pos_manual_review_resolution_checkout
    ON pos_checkout_manual_review_resolution (tenant_id, checkout_id, requested_at DESC);
