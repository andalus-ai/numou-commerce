package tech.kayys.numou.commerce.pricing.application;

/** Raised when a tenant-scoped checkout quote key is reused for a different request. */
public final class CheckoutPriceQuoteIdempotencyConflictException extends RuntimeException {
    public CheckoutPriceQuoteIdempotencyConflictException(String message) { super(message); }
}
