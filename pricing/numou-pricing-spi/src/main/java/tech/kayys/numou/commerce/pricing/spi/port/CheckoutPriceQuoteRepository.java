package tech.kayys.numou.commerce.pricing.spi.port;

import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuote;

import java.util.concurrent.CompletionStage;

/**
 * Durable tenant-scoped quote/idempotency store.
 * Implementations atomically persist the idempotency key, canonical request fingerprint,
 * and immutable quote snapshot. Same key + same fingerprint returns the original quote;
 * same key + different fingerprint must fail with a conflict.
 */
public interface CheckoutPriceQuoteRepository {
    CompletionStage<CheckoutPriceQuote> createOrGet(
            String tenantId, String idempotencyKey, String requestFingerprint,
            CheckoutPriceQuote proposedQuote);
}
