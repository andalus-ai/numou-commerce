CREATE TABLE pricing_checkout_quote (
    quote_id UUID PRIMARY KEY,
    tenant_id VARCHAR(200) NOT NULL,
    buyer_party_id VARCHAR(200) NOT NULL,
    cart_id UUID NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    currency CHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    issued_at TIMESTAMPTZ NOT NULL,
    valid_until TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_pricing_checkout_quote_tenant_key UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT uq_pricing_checkout_quote_tenant_id UNIQUE (tenant_id, quote_id),
    CONSTRAINT ck_pricing_checkout_quote_time CHECK (valid_until > issued_at)
);

CREATE INDEX ix_pricing_checkout_quote_tenant_cart
    ON pricing_checkout_quote (tenant_id, cart_id, issued_at DESC);

CREATE TABLE pricing_checkout_quote_line (
    tenant_id VARCHAR(200) NOT NULL,
    quote_id UUID NOT NULL,
    line_number INTEGER NOT NULL CHECK (line_number >= 0),
    listing_id UUID NOT NULL,
    offering_id UUID NOT NULL,
    seller_party_id VARCHAR(200) NOT NULL,
    source_price_quote_id VARCHAR(200) NOT NULL,
    product_id VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    quantity NUMERIC(38, 18) NOT NULL CHECK (quantity > 0),
    unit VARCHAR(100) NOT NULL,
    unit_price NUMERIC(38, 18) NOT NULL CHECK (unit_price >= 0),
    currency CHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    PRIMARY KEY (tenant_id, quote_id, line_number),
    CONSTRAINT uq_pricing_checkout_quote_listing UNIQUE (tenant_id, quote_id, listing_id),
    CONSTRAINT fk_pricing_checkout_quote_line_header
        FOREIGN KEY (tenant_id, quote_id)
        REFERENCES pricing_checkout_quote (tenant_id, quote_id) ON DELETE RESTRICT
);

CREATE INDEX ix_pricing_checkout_quote_line_offering
    ON pricing_checkout_quote_line (tenant_id, offering_id);
